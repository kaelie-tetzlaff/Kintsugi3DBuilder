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

import kintsugi3d.builder.core.Global;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.EventPollable;
import kintsugi3d.gl.interactive.SimpleRefreshable;
import kintsugi3d.util.ThrowingRunnable;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.function.Consumer;

public final class Rendering
{
    private static final Logger LOG = LoggerFactory.getLogger(Rendering.class);

    private static volatile Context<?> context;
    private static volatile RenderableManager<?, ?> renderableManager;
    private static volatile GraphicsRequestQueue requestQueue;
    private static volatile Thread renderingThread;
    private static boolean terminateRequested = false;

    private static final Object INITIALIZATION_LOCK = new Object();

    private Rendering()
    {
    }

    public static Context<?> getContext()
    {
        if (context != null)
        {
            //noinspection StaticVariableUsedBeforeInitialization
            return context;
        }
        else
        {
            throw new IllegalStateException("Rendering context has not been initialized.");
        }
    }

    public static RenderableManager<?, ?> getRenderableManager()
    {
        if (renderableManager != null)
        {
            //noinspection StaticVariableUsedBeforeInitialization
            return renderableManager;
        }
        else
        {
            throw new IllegalStateException("Renderable instance manager has not been initialized.");
        }
    }

    public static GraphicsRequestQueue getRequestQueue()
    {
        if (requestQueue != null)
        {
            //noinspection StaticVariableUsedBeforeInitialization
            return requestQueue;
        }
        else
        {
            throw new IllegalStateException("Rendering queue has not been initialized.");
        }
    }

    public static <ContextType extends Context<ContextType>> void initialize(
        ContextType injectedContext, @NotNull RenderableManager<ContextType, ImageBasedRenderable<ContextType>> injectedRenderableManager)
    {
        renderingThread = Thread.currentThread();

        //noinspection SynchronizationOnStaticField
        synchronized (INITIALIZATION_LOCK)
        {
            if (context == null && renderableManager == null)
            {
                // Start the request queue as soon as we have a graphics context.
                GraphicsRequestManager<ContextType> newRequestQueue = createRequestQueue(injectedContext, injectedRenderableManager);

                if (injectedRenderableManager.getOwningApp() != null)
                {
                    injectedRenderableManager.getOwningApp().addRefreshable((SimpleRefreshable) newRequestQueue::executeQueue);

                    injectedRenderableManager.getOwningApp().addPollable(new EventPollable()
                    {
                        @Override
                        public void pollEvents()
                        {
                        }

                        @Override
                        public boolean shouldTerminate()
                        {
                            return terminateRequested;
                        }
                    });

                    context = injectedContext;
                    renderableManager = injectedRenderableManager;
                    requestQueue = newRequestQueue;
                }
                else
                {
                    throw new IllegalStateException("Instance manager has not been assigned to an interactive application.");
                }
            }
            else
            {
                throw new IllegalStateException("Rendering has already been initialized.");
            }
        }
    }

    private static <ContextType extends Context<ContextType>>
    @NotNull GraphicsRequestManager<ContextType> createRequestQueue(
        ContextType injectedContext, RenderableManager<ContextType, ImageBasedRenderable<ContextType>> injectedRenderableManager)
    {
        GraphicsRequestManager<ContextType> newRequestQueue = new GraphicsRequestManager<>(injectedContext);
        newRequestQueue.setRenderableManager(injectedRenderableManager);
        newRequestQueue.setProgressMonitor(Global.io().getAggregateProgressMonitor());
        return newRequestQueue;
    }

    public static boolean hasBlockingRequest()
    {
        return requestQueue != null && getRequestQueue().hasBlockingRequest();
    }

    public static void runLater(GraphicsRequest request)
    {
        runLater(request, () -> {}, e -> {});
    }

    public static void runLater(@NotNull Runnable runnable)
    {
        runLater(runnable, () -> {}, e -> {});
    }

    public static void runNowOrLater(@NotNull Runnable runnable)
    {
        runNowOrLater(runnable, () -> {}, e -> {});
    }

    public static void runLater(GraphicsRequest request, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        getRequestQueue().addBackgroundGraphicsRequest(request, finishedCallback, errorCallback);
    }

    public static void runLater(@NotNull Runnable runnable, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        runLater(
            new GraphicsRequest()
            {
                @Override
                public <ContextType extends Context<ContextType>> void executeRequest(ContextType ignored)
                {
                    runnable.run();
                }
            },
            finishedCallback, errorCallback);
    }

    public static void runLaterThrowing(
        @NotNull ThrowingRunnable runnable, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        runLater(
            new GraphicsRequest()
            {
                @Override
                public <ContextType extends Context<ContextType>> void executeRequest(ContextType ignored) throws Exception
                {
                    runnable.run();
                }
            },
            finishedCallback, errorCallback);
    }

    public static void runNowOrLater(@NotNull Runnable runnable, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        //noinspection StaticVariableUsedBeforeInitialization
        if (Objects.equals(Thread.currentThread(), renderingThread))
        {
            // Runs immediately, bypasses queue.
            try
            {
                runnable.run();
            }
            catch (RuntimeException e)
            {
                notifyCallback(() -> errorCallback.accept(e));
                return;
            }
            catch (AssertionError e)
            {
                notifyCallback(() -> errorCallback.accept(e));
                throw e;
            }
            notifyCallback(finishedCallback);
        }
        else
        {
            getRequestQueue().addBackgroundGraphicsRequest(
                new GraphicsRequest()
                {
                    @Override
                    public <ContextType extends Context<ContextType>> void executeRequest(ContextType ignored)
                    {
                        runnable.run();
                    }
                },
                finishedCallback, errorCallback);
        }
    }

    public static void runNowOrLaterThrowing(
        @NotNull ThrowingRunnable runnable, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        //noinspection StaticVariableUsedBeforeInitialization
        if (Objects.equals(Thread.currentThread(), renderingThread))
        {
            // Runs immediately, bypasses queue.
            try
            {
                runnable.run();
            }
            catch (Exception e)
            {
                notifyCallback(() -> errorCallback.accept(e));
                return;
            }
            catch (AssertionError e)
            {
                notifyCallback(() -> errorCallback.accept(e));
                throw e;
            }

            notifyCallback(finishedCallback);
        }
        else
        {
            getRequestQueue().addBackgroundGraphicsRequest(
                new GraphicsRequest()
                {
                   @Override
                   public <ContextType extends Context<ContextType>> void executeRequest(ContextType ignored) throws Exception
                   {
                       runnable.run();
                   }
                },
                finishedCallback, errorCallback);
        }
    }

    private static void notifyCallback(Runnable callback)
    {
        //noinspection ErrorNotRethrown
        try
        {
            callback.run();
        }
        catch (RuntimeException | AssertionError e)
        {
            LOG.error("Error occurred while notifying a callback.", e);
        }
    }

    public static void clearQueue()
    {
        getRequestQueue().clear();
    }

    public static void requestTerminate()
    {
        terminateRequested = true;
    }
}
