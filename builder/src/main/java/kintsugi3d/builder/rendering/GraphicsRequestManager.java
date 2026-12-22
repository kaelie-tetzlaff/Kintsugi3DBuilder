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
import kintsugi3d.gl.interactive.CancellableRunnable;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import kintsugi3d.util.ThrowingRunnable;
import kintsugi3d.util.ThrowingSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public class GraphicsRequestManager<ContextType extends Context<ContextType>> implements GraphicsRequestQueue
{
    private static final Logger LOG = LoggerFactory.getLogger(GraphicsRequestManager.class);

    private final ContextType context;
    private final @NotNull Queue<CancellableRunnable> requestList;
    private final Collection<Runnable> requestAddedListeners = new CopyOnWriteArrayList<>();
    private volatile RenderableManager<ContextType, ImageBasedRenderable<ContextType>> renderableManager;

    private final @NotNull ProgressMonitor backgroundMonitor = new ErrorLoggingProgressMonitor();

    GraphicsRequestManager(ContextType context)
    {
        this.context = context;
        requestList = new LinkedList<>();
    }

    /**
     * Should be called once by Rendering.
     * @param renderableManager
     */
    final void setRenderableManager(RenderableManager<ContextType, ImageBasedRenderable<ContextType>> renderableManager)
    {
        this.renderableManager = renderableManager;
    }

    @Override
    public final boolean isEmpty()
    {
        // Intentionally not synchronized to prevent blocking just for a simple isEmpty check.
        // If isEmpty is called concurrently with a request being added,
        // we'll just catch the next time through the rendering loop.
        return requestList.isEmpty();
    }

    private static void tryNotify(@NotNull Runnable callback)
    {
        ThrowingRunnable.tryRun(callback::run, e -> LOG.error("Graphics request callback failed.", e));
    }

    private void notifyRequestAdded()
    {
        // Notify listeners
        for (Runnable r : requestAddedListeners)
        {
            //noinspection ErrorNotRethrown
            try
            {
                r.run();
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred in request added listener.", e);
            }
        }
    }

    private static void tryRun(
        @NotNull ThrowingRunnable runnable, @NotNull ProgressMonitor requestMonitor, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        if (runnable.tryRun(e -> handleException(e, requestMonitor, errorCallback)))
        {
            // finishedCallback should only run on success.
            requestMonitor.complete();
            tryNotify(finishedCallback);
        }
    }

    private static void handleException(Throwable throwable, @NotNull ProgressMonitor monitor, @NotNull Consumer<Throwable> errorCallback)
    {
        if (throwable instanceof UserCancellationException)
        {
            monitor.cancelComplete((UserCancellationException) throwable);
        }
        else
        {
            monitor.fail(throwable);
        }

        tryNotify(() -> errorCallback.accept(throwable));
    }

    /**
     * Returns null if another blocking request is already queued.
     * Otherwise, register this request as a blocking request and return a progress monitor bound to the request.
     * @param request
     * @return
     */
    public static @Nullable ProgressMonitor tryStartBlockingRequest(@NotNull Object request, @NotNull Consumer<Throwable> errorCallback)
    {
        return ThrowingSupplier.tryGet(() -> BlockingMonitorAuthority.getInstance().start(request),
            e -> tryNotify(() -> errorCallback.accept(e)));
    }

    @Override
    public final void addRequestAddedListener(Runnable listener)
    {
        requestAddedListeners.add(listener);
    }

    @Override
    public final void addBackgroundImageBasedGraphicsRequest(@NotNull ImageBasedGraphicsRequest request)
    {
        addBackgroundImageBasedGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final void addBackgroundImageBasedGraphicsRequest(@NotNull ImageBasedGraphicsRequest request,
                                                             @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        synchronized (requestList)
        {
            requestList.add(new CancellableRunnable(
                () -> tryRun(() -> request.executeRequest(renderableManager.getMainRenderable(), backgroundMonitor),
                    backgroundMonitor, finishedCallback, errorCallback),
                errorCallback));
        }

        // Notify listeners
        notifyRequestAdded();
    }

    @Override
    public final boolean addImageBasedGraphicsRequest(@NotNull ImageBasedGraphicsRequest request)
    {
        return addImageBasedGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final boolean addImageBasedGraphicsRequest(
        @NotNull ImageBasedGraphicsRequest request, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        // Return early if another blocking request is already queued.
        // Otherwise, register this request as a blocking request.
        ProgressMonitor requestMonitor = tryStartBlockingRequest(request, errorCallback);
        if (requestMonitor == null)
        {
            return false;
        }
        else
        {
            // Return early if another blocking request is already queued.
            // Otherwise, register this request as a blocking request.
            Consumer<Throwable> wrappedErrorCallback = throwable -> handleException(throwable, requestMonitor, errorCallback);
            synchronized (requestList)
            {
                requestList.add(new CancellableRunnable(
                    () -> tryRun(() -> request.executeRequest(renderableManager.getMainRenderable(), requestMonitor),
                        requestMonitor, finishedCallback, errorCallback),
                    wrappedErrorCallback));
            }

            // Notify listeners
            notifyRequestAdded();
            return true;
        }
    }

    @Override
    public final void addBackgroundTextureReplacementGraphicsRequest(@NotNull TextureReplacementGraphicsRequest request)
    {
        addBackgroundTextureReplacementGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final void addBackgroundTextureReplacementGraphicsRequest(
        @NotNull TextureReplacementGraphicsRequest request, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        synchronized (requestList)
        {
            requestList.add(new CancellableRunnable(
                () -> tryRun(() ->
                    {
                        @NotNull ImageBasedRenderable<ContextType> mainRenderable = renderableManager.getMainRenderable();
                        mainRenderable.getResources().replaceTextureResources(
                            request.executeRequest(mainRenderable, backgroundMonitor), backgroundMonitor);
                    }, backgroundMonitor, finishedCallback, errorCallback),
                errorCallback));
        }

        // Notify listeners
        notifyRequestAdded();
    }

    @Override
    public final boolean addTextureReplacementGraphicsRequest(@NotNull TextureReplacementGraphicsRequest request)
    {
        return addTextureReplacementGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final boolean addTextureReplacementGraphicsRequest(
        @NotNull TextureReplacementGraphicsRequest request, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        // Return early if another blocking request is already queued.
        // Otherwise, register this request as a blocking request.
        ProgressMonitor requestMonitor = tryStartBlockingRequest(request, errorCallback);
        if (requestMonitor == null)
        {
            return false;
        }
        else
        {

            synchronized (requestList)
            {
                requestList.add(new CancellableRunnable(
                    () -> tryRun(() ->
                        {
                            @NotNull ImageBasedRenderable<ContextType> mainRenderable = renderableManager.getMainRenderable();
                            mainRenderable.getResources().replaceTextureResources(
                                request.executeRequest(mainRenderable, requestMonitor), requestMonitor);
                        },
                        requestMonitor, finishedCallback, errorCallback),
                    throwable -> handleException(throwable, requestMonitor, errorCallback)));
            }

            notifyRequestAdded();
            return true;
        }
    }

    /**
     * Add a graphics request without a loading monitor
     *
     * @param request
     */
    @Override
    public final void addBackgroundGraphicsRequest(@NotNull GraphicsRequest request)
    {
        addBackgroundGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final void addBackgroundGraphicsRequest(@NotNull GraphicsRequest request,
                                                   @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        synchronized (requestList)
        {
            requestList.add(new CancellableRunnable(
                () -> tryRun(() -> request.executeRequest(context), backgroundMonitor, finishedCallback, errorCallback),
                errorCallback));
        }

        notifyRequestAdded();
    }

    @Override
    public final boolean addGraphicsRequest(@NotNull ProgressMonitoredGraphicsRequest request)
    {
        return addGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final boolean addGraphicsRequest(@NotNull ProgressMonitoredGraphicsRequest request,
                                            @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        // Return early if another blocking request is already queued.
        // Otherwise, register this request as a blocking request.
        ProgressMonitor requestMonitor = tryStartBlockingRequest(request, errorCallback);
        if (requestMonitor == null)
        {
            return false;
        }
        else
        {
            synchronized (requestList)
            {
                requestList.add(new CancellableRunnable(
                    () -> tryRun(() -> request.executeRequest(context, requestMonitor), requestMonitor, finishedCallback, errorCallback),
                    throwable -> handleException(throwable, requestMonitor, errorCallback)));
            }

            // Notify listeners
            notifyRequestAdded();

            return true;
        }
    }

    @Override
    public final void clear()
    {
        List<CancellableRunnable> toCancel;
        synchronized (requestList)
        {
            // Make a copy while synchronized
            toCancel = new ArrayList<>(requestList);
            requestList.clear();
        }

        // Cancel all the runnables that were just cleared from the list so that their callbacks aren't left hanging.
        for (CancellableRunnable r : toCancel)
        {
            r.cancel();
        }
    }

    public final void executeQueue()
    {
        context.makeContextCurrent();

        while (!requestList.isEmpty())
        {
            Runnable nextRequest;

            synchronized (requestList)
            {
                nextRequest = requestList.peek();
            }

            if (nextRequest != null)
            {
                try
                {
                    nextRequest.run(); // Peek first to ensure that isEmpty() returns false when called from other threads.
                }
                finally
                {
                    // Use finally block to clean up in case of AssertionErrors or other critical failures.
                    synchronized (requestList)
                    {
                        // Need to double-check request identity because the request itself may have cleared the queue
                        // and possibly even enqueued another request.
                        if (Objects.equals(requestList.peek(), nextRequest))
                        {
                            requestList.poll(); // Once the task is done, remove the request from the queue.
                        }
                    }
                }
            }
        }
    }

}
