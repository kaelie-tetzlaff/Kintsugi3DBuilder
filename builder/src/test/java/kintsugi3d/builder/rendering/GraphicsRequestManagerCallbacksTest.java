/*
 * Copyright (c) 2019 - 2026 Seth Berrier, Kaelie Tetzlaff, Jacob Buelow, Luke Denney, Ian Anderson, Zoe Cuthrell, Blane Suess, Isaac Tesch,
 *                           Nathaniel Willius, Atlas Collins, Simon Cao, Joe Luther, Jakob Schmucki, Nathan Sunday, Joseph O'Connor
 * Copyright (c) 2019 The Regents of the University of Minnesota
 *
 * Licensed under GPLv3
 * ( http://www.gnu.org/licenses/gpl-3.0.html )
 *
 * This code is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty
 * of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 */

package kintsugi3d.builder.rendering;

import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@SuppressWarnings({"AnonymousInnerClassMayBeStatic", "NewMethodNamingConvention"})
class GraphicsRequestManagerCallbacksTest
{
    private interface TestContext extends Context<TestContext> {}

    private static <T> @NotNull T proxy(@NotNull Class<T> type)
    {
        //noinspection SuspiciousInvocationHandlerImplementation,ReturnOfNull
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
            (instance, method, args) -> null));
    }

    private static @NotNull ProgressMonitoredGraphicsRequest request(@NotNull Runnable action)
    {
        return new ProgressMonitoredGraphicsRequest()
        {
            @Override
            public <C extends Context<C>> void executeRequest(C context, @NotNull ProgressMonitor monitor)
            {
                action.run();
            }
        };
    }

    @Test
    final void blockingCallbacksReportSuccessFailureAndRejection()
    {
        GraphicsRequestManager<TestContext> queue = new GraphicsRequestManager<>(proxy(TestContext.class));
        AtomicInteger completed = new AtomicInteger();
        AtomicReference<Throwable> error = new AtomicReference<>();
        RuntimeException failure = new RuntimeException("failure");

        assertTrue(queue.addGraphicsRequest(request(() -> {}), () ->
        {
            completed.incrementAndGet();
            assertTrue(queue.addGraphicsRequest(request(() ->
            {
                //noinspection ProhibitedExceptionThrown
                throw failure;
            }), completed::incrementAndGet, error::set));
        }, error::set));
        assertFalse(queue.addGraphicsRequest(request(() -> {}), completed::incrementAndGet, error::set));
        assertInstanceOf(IllegalStateException.class, error.get());
        error.set(null);

        queue.executeQueue();
        assertEquals(1, completed.get());
        assertSame(failure, error.get());
        assertFalse(BlockingMonitorAuthority.getInstance().hasBlockingRequest());
    }

    @Test
    final void test_backgroundCallbacksReportCancellationAndDoNotTurnCallbackFailuresIntoRequestFailures()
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
        }, completed::incrementAndGet, Assertions::fail);

        queue.executeQueue();
        assertSame(cancellation, error.get());
        assertEquals(1, completed.get());
        assertTrue(queue.isEmpty());
    }
}
