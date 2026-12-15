package kintsugi3d.builder.rendering;

import kintsugi3d.builder.resources.project.texture.TextureResources;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class GraphicsRequestManagerCallbacksTest
{
    private interface TestContext extends Context<TestContext> {}

    private static <T> T proxy(Class<T> type)
    {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
            (instance, method, args) -> null));
    }

    private static ProgressMonitoredGraphicsRequest request(Runnable action)
    {
        return new ProgressMonitoredGraphicsRequest()
        {
            @Override
            public <C extends Context<C>> void executeRequest(C context, ProgressMonitor monitor)
            {
                action.run();
            }
        };
    }

    @Test
    void blockingCallbacksReportSuccessFailureAndRejection()
    {
        GraphicsRequestManager<TestContext> queue = new GraphicsRequestManager<>(proxy(TestContext.class));
        AtomicInteger completed = new AtomicInteger();
        AtomicReference<Throwable> error = new AtomicReference<>();
        RuntimeException failure = new RuntimeException("failure");

        assertTrue(queue.addGraphicsRequest(request(() -> {}), () ->
        {
            completed.incrementAndGet();
            assertTrue(queue.addGraphicsRequest(request(() -> { throw failure; }), completed::incrementAndGet, error::set));
        }, error::set));
        assertFalse(queue.addGraphicsRequest(request(() -> {}), completed::incrementAndGet, error::set));
        assertInstanceOf(IllegalStateException.class, error.get());
        error.set(null);

        queue.executeQueue();
        assertEquals(1, completed.get());
        assertSame(failure, error.get());
        assertFalse(queue.hasBlockingRequest());
    }

    @Test
    void backgroundCallbacksReportCancellationAndDoNotTurnCallbackFailuresIntoRequestFailures()
    {
        GraphicsRequestManager<TestContext> queue = new GraphicsRequestManager<>(proxy(TestContext.class));
        AtomicReference<Throwable> error = new AtomicReference<>();
        AtomicInteger completed = new AtomicInteger();
        UserCancellationException cancellation = new UserCancellationException();
        queue.addBackgroundGraphicsRequest(new GraphicsRequest()
        {
            @Override
            public <C extends Context<C>> void executeRequest(C context) throws UserCancellationException
            {
                throw cancellation;
            }
        }, completed::incrementAndGet, error::set);
        queue.addBackgroundGraphicsRequest(new GraphicsRequest()
        {
            @Override
            public <C extends Context<C>> void executeRequest(C context)
            {
            }
        }, () -> { throw new IllegalStateException("callback"); }, e -> fail("callback failure is not a request failure"));
        queue.addBackgroundGraphicsRequest(new GraphicsRequest()
        {
            @Override
            public <C extends Context<C>> void executeRequest(C context)
            {
            }
        }, completed::incrementAndGet, e -> fail(e));

        queue.executeQueue();
        assertSame(cancellation, error.get());
        assertEquals(1, completed.get());
        assertTrue(queue.isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deferredImageRequestsRetainCallbacksAndTextureFailuresAreReported()
    {
        GraphicsRequestManager<TestContext> queue = new GraphicsRequestManager<>(proxy(TestContext.class));
        AtomicReference<ImageBasedRenderable<TestContext>> renderable = new AtomicReference<>();
        List<Consumer<?>> deferred = new ArrayList<>();
        RenderableManager<TestContext, ImageBasedRenderable<TestContext>> manager =
            (RenderableManager<TestContext, ImageBasedRenderable<TestContext>>) Proxy.newProxyInstance(
                RenderableManager.class.getClassLoader(), new Class<?>[] { RenderableManager.class },
                (instance, method, args) ->
                {
                    if (method.getName().equals("getMainRenderable")) return renderable.get();
                    if (method.getName().equals("addMainRenderableLoadCallback")) deferred.add((Consumer<?>) args[0]);
                    return null;
                });
        queue.setRenderableManager(manager);
        AtomicInteger completed = new AtomicInteger();
        AtomicReference<Throwable> error = new AtomicReference<>();
        ImageBasedGraphicsRequest imageRequest = new ImageBasedGraphicsRequest()
        {
            @Override
            public <C extends Context<C>> void executeRequest(ReadonlyImageBasedRenderable<C> instance, ProgressMonitor monitor)
            {
            }
        };
        queue.addBackgroundImageBasedGraphicsRequest(imageRequest, completed::incrementAndGet, error::set);
        assertEquals(1, deferred.size());
        assertTrue(queue.isEmpty());
        renderable.set((ImageBasedRenderable<TestContext>) proxy(ImageBasedRenderable.class));
        deferred.get(0).accept(null);
        queue.executeQueue();
        assertEquals(1, completed.get());
        assertNull(error.get());

        RuntimeException failure = new RuntimeException("texture");
        TextureReplacementGraphicsRequest textureRequest = new TextureReplacementGraphicsRequest()
        {
            @Override
            public <C extends Context<C>> TextureResources<C> executeRequest(ReadonlyImageBasedRenderable<C> instance, ProgressMonitor monitor)
            {
                throw failure;
            }
        };
        AtomicInteger notifications = new AtomicInteger();
        queue.addRequestAddedListener(notifications::incrementAndGet);
        assertTrue(queue.addTextureReplacementGraphicsRequest(textureRequest, completed::incrementAndGet, error::set));
        assertEquals(1, notifications.get());
        queue.executeQueue();
        assertSame(failure, error.get());
        assertEquals(1, completed.get());
    }
}
