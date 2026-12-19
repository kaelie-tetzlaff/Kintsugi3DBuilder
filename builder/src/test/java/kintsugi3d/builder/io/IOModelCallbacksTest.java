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
    @SuppressWarnings({"unchecked", "AccessOfSystemProperties", "ProhibitedExceptionThrown"})
    final void test_loadCallbacksFollowTheActualLoadAndReportFailures(@TempDir Path temp) throws IOException, InterruptedException
    {
        String oldHome = System.getProperty("user.home");
        System.setProperty("user.home", temp.toString());
        try
        {
            ProjectModel project = (ProjectModel) Proxy.newProxyInstance(ProjectModel.class.getClassLoader(),
                new Class<?>[] { ProjectModel.class }, (instance, method, args) ->
                {
                    if ("reset".equals(method.getName()) && args != null)
                    {
                        ((Runnable) args[0]).run();
                    }
                    else if ("parseXMLDocument".equals(method.getName()))
                    {
                        ((Runnable) args[1]).run();
                    }
                    //noinspection ReturnOfNull,SuspiciousInvocationHandlerImplementation
                    return null;
                });
            Kintsugi3DBuilderState state = (Kintsugi3DBuilderState) Proxy.newProxyInstance(
                Kintsugi3DBuilderState.class.getClassLoader(), new Class<?>[] { Kintsugi3DBuilderState.class },
                (instance, method, args) ->
                {
                    //noinspection ReturnOfNull,SuspiciousInvocationHandlerImplementation
                    return "getProjectModel".equals(method.getName()) ? project : null;
                });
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
                    if ("setProgressMonitor".equals(method.getName()))
                    {
                        monitor.set((ProgressMonitor) args[0]);
                    }
                    else if ("unload".equals(method.getName()))
                    {
                        ((Runnable) args[0]).run();
                    }
                    else if (method.getName().startsWith("loadFrom"))
                    {
                        loads.incrementAndGet();
                        if (releaseLoad.get() != null)
                        {
                            loadEntered.get().countDown();
                            releaseLoad.get().await();
                        }
                        Throwable failure = loadFailure.get();
                        if (failure != null)
                        {
                            throw failure;
                        }
                        monitor.get().complete();
                    }

                    //noinspection ReturnOfNull,SuspiciousInvocationHandlerImplementation
                    return null;
                });
            io.initialize(handler);

            //noinspection SuspiciousInvocationHandlerImplementation,ReturnOfNull
            TestContext context = (TestContext) Proxy.newProxyInstance(TestContext.class.getClassLoader(),
                new Class<?>[] { TestContext.class }, (instance, method, args) -> null);
            @SuppressWarnings("DataFlowIssue") InteractiveApplication app = new InteractiveApplication(null, null);
            RenderableManager<TestContext, ImageBasedRenderable<TestContext>> renderableManager =
                (RenderableManager<TestContext, ImageBasedRenderable<TestContext>>) Proxy.newProxyInstance(
                    RenderableManager.class.getClassLoader(), new Class<?>[] { RenderableManager.class },
                    (instance, method, args) ->
                    {
                        //noinspection ReturnOfNull,SuspiciousInvocationHandlerImplementation
                        return "getOwningApp".equals(method.getName()) ? app : null;
                    });
            Rendering.initialize(context, renderableManager);

            File source = temp.resolve("source.xml").toFile();
            File vset = temp.resolve("project.vset").toFile();
            File projectFile = temp.resolve("project.k3d").toFile();
            Files.writeString(projectFile.toPath(), "<Project><ViewSet src=\"project.vset\"/></Project>");

            //noinspection DataFlowIssue
            assertNull(await((ok, error) ->
                io.requestLoadFromLooseFiles(null, "test", source, new ViewSetLoadOptions(), ok, error)));
            assertNull(await((ok, error) ->
                io.requestHotSwapLooseFiles("test", source, new ViewSetLoadOptions(), ok, error)));
            //noinspection DataFlowIssue
            assertNull(await((ok, error) ->
                io.requestLoadFromMetashapeModel(null, null, ok, error)));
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
            //noinspection DataFlowIssue
            assertSame(failure, await((ok, error) ->
                io.requestLoadFromLooseFiles(null, "test", source, new ViewSetLoadOptions(), ok, error)));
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
