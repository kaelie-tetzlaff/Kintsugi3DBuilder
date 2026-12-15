package kintsugi3d.builder.io;

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.GlobalBootstrap;
import kintsugi3d.builder.core.Kintsugi3DBuilderState;
import kintsugi3d.builder.rendering.ImageBasedRenderable;
import kintsugi3d.builder.rendering.RenderableManager;
import kintsugi3d.builder.rendering.Rendering;
import kintsugi3d.builder.state.project.ProjectModel;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.InteractiveApplication;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class IOModelCallbacksTest
{
    private interface TestContext extends Context<TestContext> {}

    @Test
    @SuppressWarnings("unchecked")
    void loadCallbacksFollowTheActualLoadAndReportFailures(@TempDir Path temp) throws Exception
    {
        String oldHome = System.getProperty("user.home");
        System.setProperty("user.home", temp.toString());
        try
        {
            ProjectModel project = (ProjectModel) Proxy.newProxyInstance(ProjectModel.class.getClassLoader(),
                new Class<?>[] { ProjectModel.class }, (instance, method, args) ->
                {
                    if (method.getName().equals("reset") && args != null) ((Runnable) args[0]).run();
                    if (method.getName().equals("parseXMLDocument")) ((Runnable) args[1]).run();
                    return null;
                });
            Kintsugi3DBuilderState state = (Kintsugi3DBuilderState) Proxy.newProxyInstance(
                Kintsugi3DBuilderState.class.getClassLoader(), new Class<?>[] { Kintsugi3DBuilderState.class },
                (instance, method, args) -> method.getName().equals("getProjectModel") ? project : null);
            GlobalBootstrap.initialize(state, new SimpleLoadOptionsModel());
            IO io = Global.io();
            AtomicReference<ProgressMonitor> monitor = new AtomicReference<>();
            AtomicReference<Throwable> loadFailure = new AtomicReference<>();
            AtomicReference<CountDownLatch> loadEntered = new AtomicReference<>();
            AtomicReference<CountDownLatch> releaseLoad = new AtomicReference<>();
            AtomicInteger loads = new AtomicInteger();
            IOHandler handler = (IOHandler) Proxy.newProxyInstance(IOHandler.class.getClassLoader(), new Class<?>[] { IOHandler.class },
                (instance, method, args) ->
                {
                    if (method.getName().equals("setProgressMonitor")) monitor.set((ProgressMonitor) args[0]);
                    if (method.getName().equals("unload")) ((Runnable) args[0]).run();
                    if (method.getName().startsWith("loadFrom"))
                    {
                        loads.incrementAndGet();
                        if (releaseLoad.get() != null)
                        {
                            loadEntered.get().countDown();
                            releaseLoad.get().await();
                        }
                        Throwable failure = loadFailure.get();
                        if (failure != null) throw failure;
                        monitor.get().complete();
                    }
                    return null;
                });
            io.initialize(handler);

            TestContext context = (TestContext) Proxy.newProxyInstance(TestContext.class.getClassLoader(),
                new Class<?>[] { TestContext.class }, (instance, method, args) -> null);
            InteractiveApplication app = new InteractiveApplication(null, null);
            RenderableManager<TestContext, ImageBasedRenderable<TestContext>> renderableManager =
                (RenderableManager<TestContext, ImageBasedRenderable<TestContext>>) Proxy.newProxyInstance(
                    RenderableManager.class.getClassLoader(), new Class<?>[] { RenderableManager.class },
                    (instance, method, args) -> method.getName().equals("getOwningApp") ? app : null);
            Rendering.initialize(context, renderableManager);

            File source = temp.resolve("source.xml").toFile();
            File vset = temp.resolve("project.vset").toFile();
            File projectFile = temp.resolve("project.k3d").toFile();
            Files.writeString(projectFile.toPath(), "<Project><ViewSet src=\"project.vset\"/></Project>");

            assertNull(await((ok, error) -> io.requestLoadFromLooseFiles(null, "test", source, new ViewSetLoadOptions(), ok, error)));
            assertNull(await((ok, error) -> io.requestHotSwapLooseFiles("test", source, new ViewSetLoadOptions(), ok, error)));
            assertNull(await((ok, error) -> io.requestLoadFromMetashapeModel(null, null, ok, error)));
            CountDownLatch entered = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            CountDownLatch completed = new CountDownLatch(1);
            AtomicReference<Throwable> unexpectedError = new AtomicReference<>();
            loadEntered.set(entered);
            releaseLoad.set(release);
            io.requestLoadExistingProject(vset, completed::countDown, e ->
            {
                unexpectedError.set(e);
                completed.countDown();
            });
            try
            {
                assertTrue(entered.await(10, TimeUnit.SECONDS));
                assertEquals(1, completed.getCount());
            }
            finally
            {
                release.countDown();
            }
            assertTrue(completed.await(10, TimeUnit.SECONDS));
            assertNull(unexpectedError.get());
            releaseLoad.set(null);
            assertNull(await((ok, error) -> io.requestLoadExistingProject(projectFile, ok, error)));
            assertEquals(5, loads.get());

            IOException failure = new IOException("load failed");
            loadFailure.set(failure);
            assertSame(failure, await((ok, error) -> io.requestLoadFromLooseFiles(null, "test", source, new ViewSetLoadOptions(), ok, error)));
            UserCancellationException cancellation = new UserCancellationException();
            loadFailure.set(cancellation);
            assertSame(cancellation, await((ok, error) -> io.requestLoadExistingProject(vset, ok, error)));

            loadFailure.set(null);
            Files.writeString(projectFile.toPath(), "<Project/>");
            assertInstanceOf(IOException.class, await((ok, error) -> io.requestLoadExistingProject(projectFile, ok, error)));
            assertEquals(7, loads.get());
        }
        finally
        {
            System.setProperty("user.home", oldHome);
        }
    }

    private static Throwable await(BiConsumer<Runnable, Consumer<Throwable>> request) throws InterruptedException
    {
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger callbackCount = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        request.accept(() ->
        {
            callbackCount.incrementAndGet();
            done.countDown();
        }, error ->
        {
            failure.set(error);
            callbackCount.incrementAndGet();
            done.countDown();
        });
        assertTrue(done.await(10, TimeUnit.SECONDS), "load callback timed out");
        assertEquals(1, callbackCount.get());
        return failure.get();
    }
}
