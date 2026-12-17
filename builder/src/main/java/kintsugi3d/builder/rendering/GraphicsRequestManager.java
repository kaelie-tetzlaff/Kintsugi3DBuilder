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

import kintsugi3d.builder.resources.project.texture.TextureResources;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.interactive.*;
import kintsugi3d.util.ThrowingRunnable;
import kintsugi3d.util.ThrowingSupplier;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class GraphicsRequestManager<ContextType extends Context<ContextType>> implements GraphicsRequestQueue
{
    private static final Logger LOG = LoggerFactory.getLogger(GraphicsRequestManager.class);

    public static final String CANCELLED_MESSAGE = "The operation was cancelled.";
    public static final String ERROR_MESSAGE = "An error occurred during the operation.";

    private final ContextType context;
    private final @NotNull Queue<CancellableRunnable> requestList;
    private final Collection<Runnable> requestAddedListeners = new CopyOnWriteArrayList<>();
    private volatile RenderableManager<ContextType, ImageBasedRenderable<ContextType>> renderableManager;
    private volatile @NotNull ProgressMonitor progressMonitor = new DefaultProgressMonitor();

    private final AtomicReference<Object> currentBlockingRequest = new AtomicReference<>();

    GraphicsRequestManager(ContextType context)
    {
        this.context = context;
        requestList = new LinkedList<>();
    }

    @Override
    public final boolean hasBlockingRequest()
    {
        return currentBlockingRequest.get() != null;
    }

    /**
     * Should be called once by Rendering.
     * @param renderableManager
     */
    final void setRenderableManager(RenderableManager<ContextType, ImageBasedRenderable<ContextType>> renderableManager)
    {
        this.renderableManager = renderableManager;
    }

    /**
     * Should be called once by Rendering.
     * @param progressMonitor
     */
    final void setProgressMonitor(@NotNull ProgressMonitor progressMonitor)
    {
        this.progressMonitor = progressMonitor;
    }

    @Override
    public final boolean isEmpty()
    {
        // Intentionally not synchronized to prevent blocking just for a simple isEmpty check.
        // If isEmpty is called concurrently with a request being added,
        // we'll just catch the next time through the rendering loop.
        return requestList.isEmpty();
    }

    private static void logCancellation(Throwable e)
    {
        LOG.info(CANCELLED_MESSAGE, e);
    }

    private void handleCancellation(UserCancellationException e)
    {
        logCancellation(e);
        progressMonitor.cancelComplete(e);
    }

    private static void logException(@NotNull Throwable e)
    {
        Throwable cause = e.getCause();
        if (cause instanceof UserCancellationException)
        {
            logCancellation(cause);
        }
        else
        {
            LOG.error(ERROR_MESSAGE, e);
        }
    }

    private void handleException(@NotNull Throwable e)
    {
        Throwable cause = e.getCause();
        if (cause instanceof UserCancellationException)
        {
            handleCancellation((UserCancellationException) cause);
        }
        else
        {
            logException(e);
            progressMonitor.fail(e);
        }
    }

    private static void notifyCallback(Consumer<Throwable> errorCallback, @NotNull Throwable failure)
    {
        notifyCallback(() -> errorCallback.accept(failure));
    }

    private static void notifyCallback(Runnable finishedCallback)
    {
        try
        {
            finishedCallback.run();
        }
        catch (RuntimeException e)
        {
            callbackFailed(e);
        }
        catch (AssertionError e)
        {
            callbackFailed(e);
            throw e;
        }
    }

    private static void callbackFailed(Throwable e)
    {
        LOG.error("Graphics request callback failed.", e);
    }

    static void tryRunBackground(ThrowingRunnable runnable, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        // Suppress warning about catching and not rethrowing AssertionError.
        // The request should effectively be regarded a "sandbox" where a critical logic error
        // should not result in the application terminating.
        try
        {
            runnable.run();
        }
        catch (UserCancellationException e)
        {
            logCancellation(e);
            notifyCallback(errorCallback, e);
            return;
        }
        catch (Exception e)
        {
            logException(e);
            notifyCallback(errorCallback, e);
            return;
        }
        catch (AssertionError e)
        {
            logException(e);
            notifyCallback(errorCallback, e);
            throw e;
        }

        // Due to early returns on exception cases, finishedCallback should only run on success.
        notifyCallback(finishedCallback);
    }

    private void tryRun(ThrowingRunnable runnable, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        // Suppress warning about catching and not rethrowing AssertionError.
        // The request should effectively be regarded a "sandbox" where a critical logic error
        // should not result in the application terminating.
        try
        {
            progressMonitor.start();
            runnable.run();
            clearBlockingRequest();
        }
        catch (UserCancellationException e)
        {
            handleCancellation(e);
            clearBlockingRequest();
            notifyCallback(errorCallback, e);
            return;
        }
        catch (Exception e)
        {
            handleException(e);
            clearBlockingRequest();
            notifyCallback(errorCallback, e);
            return;
        }
        catch (AssertionError e)
        {
            handleException(e);
            clearBlockingRequest();
            notifyCallback(errorCallback, e);
            throw e;
        }

        // Due to early returns on exception cases, progressMonitor::complete and finishedCallback should only run on success.
        notifyCallback(progressMonitor::complete);
        notifyCallback(finishedCallback);
    }

    private void tryReplaceTexturesBackground(
        ThrowingSupplier<TextureResources<ContextType>> supplier, Consumer<TextureResources<ContextType>> consumer, Consumer<Throwable> errorCallback)
    {
        TextureResources<ContextType> result;

        // Suppress warning about catching and not rethrowing AssertionError.
        // The request should effectively be regarded a "sandbox" where a critical logic error
        // should not result in the application terminating.
        try
        {
            result = supplier.get();
        }
        catch (UserCancellationException e)
        {
            logCancellation(e);
            notifyCallback(errorCallback, e);
            return;
        }
        catch (Exception e)
        {
            logException(e);
            notifyCallback(errorCallback, e);
            return;
        }
        catch (AssertionError e)
        {
            logException(e);
            notifyCallback(errorCallback, e);
            throw e;
        }

        // Due to early returns on exception cases, consumer should only run on success.
        // Treat the consumer as any other callback in that we will catch exceptions but won't fire errorCallback.
        // If errorCallback is appropriate, that decision is delegated to the consumer.
        notifyCallback(() -> consumer.accept(result));
    }

    private void tryReplaceTextures(
        ThrowingSupplier<TextureResources<ContextType>> supplier, BiConsumer<TextureResources<ContextType>, ProgressMonitor> consumer,
        Consumer<Throwable> errorCallback)
    {
        TextureResources<ContextType> result;

        // Suppress warning about catching and not rethrowing AssertionError.
        // The request should effectively be regarded a "sandbox" where a critical logic error
        // should not result in the application terminating.
        try
        {
            progressMonitor.start();
            result = supplier.get();
            clearBlockingRequest();
        }
        catch (UserCancellationException e)
        {
            handleCancellation(e);
            clearBlockingRequest();
            notifyCallback(errorCallback, e);
            return;
        }
        catch (Exception e)
        {
            handleException(e);
            clearBlockingRequest();
            notifyCallback(errorCallback, e);
            return;
        }
        catch (AssertionError e)
        {
            handleException(e);
            clearBlockingRequest();
            notifyCallback(errorCallback, e);
            throw e;
        }

        // Due to early returns on exception cases, consumer should only run on success.
        // Treat the consumer as any other callback in that we will catch exceptions but won't fire errorCallback.
        // If errorCallback is appropriate, that decision is delegated to the consumer.
        notifyCallback(() -> consumer.accept(result, progressMonitor));
    }

    /**
     * Returns true if another blocking request is already queued.
     * Otherwise, return false and register this request as a blocking request.
     * @param request
     * @return
     */
    private boolean checkBlocked(@NotNull Object request, Consumer<Throwable> errorCallback)
    {
        boolean blocked;
        synchronized (currentBlockingRequest)
        {
            blocked = currentBlockingRequest.get() != null;
            if (!blocked)
            {
                currentBlockingRequest.set(request);
            }
        }

        if (blocked)
        {
            progressMonitor.blocked();
            notifyCallback(errorCallback, new IllegalStateException("Another graphics request is in progress."));
            return true;
        }
        else
        {
            return false;
        }
    }

    private void clearBlockingRequest()
    {
        currentBlockingRequest.set(null);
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

    private void clearBlockingRequestAndErrorCallback(Consumer<Throwable> errorCallback, Throwable throwable)
    {
        clearBlockingRequest();
        errorCallback.accept(throwable);
    }

    @Override
    public final void addBackgroundImageBasedGraphicsRequest(@NotNull ImageBasedGraphicsRequest request,
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        renderableManager.tryRunNowOtherwiseWhenLoaded(new CancellableConsumer<>(
            mainRenderable ->
            {
                synchronized (requestList)
                {
                    requestList.add(new CancellableRunnable(() ->
                    {
                        // Check again for null, just in case
                        tryRunBackground(() -> request.executeRequest(mainRenderable, new DefaultProgressMonitor()),
                            finishedCallback, errorCallback);
                    }, errorCallback));
                }

                // Notify listeners
                for (Runnable r :  requestAddedListeners)
                {
                    r.run();
                }
            },
            errorCallback));
    }

    @Override
    public final boolean addImageBasedGraphicsRequest(@NotNull ImageBasedGraphicsRequest request)
    {
        return addImageBasedGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final boolean addImageBasedGraphicsRequest(@NotNull ImageBasedGraphicsRequest request,
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        if (checkBlocked(request, errorCallback))
        {
            return false;
        }
        else
        {
            Consumer<Throwable> wrappedErrorCallback = throwable -> clearBlockingRequestAndErrorCallback(errorCallback, throwable);
            return renderableManager.tryRunNowOtherwiseWhenLoaded(new CancellableConsumer<>(
                mainRenderable ->
                {
                    synchronized (requestList)
                    {
                        requestList.add(new CancellableRunnable(
                            () -> tryRun(() -> request.executeRequest(mainRenderable, progressMonitor), finishedCallback, errorCallback),
                            wrappedErrorCallback));
                    }

                    // Notify listeners
                    for (Runnable r : requestAddedListeners)
                    {
                        r.run();
                    }
                },
                wrappedErrorCallback));
        }
    }

    @Override
    public final void addBackgroundTextureReplacementGraphicsRequest(@NotNull TextureReplacementGraphicsRequest request)
    {
        addBackgroundTextureReplacementGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final void addBackgroundTextureReplacementGraphicsRequest(@NotNull TextureReplacementGraphicsRequest request,
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        renderableManager.tryRunNowOtherwiseWhenLoaded(new CancellableConsumer<>(
            mainRenderable ->
            {
                synchronized (requestList)
                {
                    requestList.add(new CancellableRunnable(
                        () -> tryReplaceTexturesBackground(
                            () -> request.executeRequest(mainRenderable, new DefaultProgressMonitor()),
                            textures -> mainRenderable.getResources().replaceTextureResources(textures, finishedCallback, errorCallback),
                            errorCallback),
                        errorCallback));
                }

                // Notify listeners
                for (Runnable r :  requestAddedListeners)
                {
                    r.run();
                }
            },
            errorCallback));
    }

    @Override
    public final boolean addTextureReplacementGraphicsRequest(@NotNull TextureReplacementGraphicsRequest request)
    {
        return addTextureReplacementGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final boolean addTextureReplacementGraphicsRequest(@NotNull TextureReplacementGraphicsRequest request,
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        // Return early if another blocking request is already queued.
        // Otherwise, register this request as a blocking request.
        if (checkBlocked(request, errorCallback))
        {
            return false;
        }
        else
        {
            Consumer<Throwable> wrappedErrorCallback = throwable -> clearBlockingRequestAndErrorCallback(errorCallback, throwable);

            return renderableManager.tryRunNowOtherwiseWhenLoaded(new CancellableConsumer<>(
                mainRenderable ->
                {
                    synchronized (requestList)
                    {
                        requestList.add(new CancellableRunnable(
                            () -> tryReplaceTextures(
                                () -> request.executeRequest(mainRenderable, progressMonitor),
                                (textures, p) -> mainRenderable.getResources().replaceTextureResources(
                                    textures,
                                    () ->
                                    {
                                        // Wrap progressMonitor::complete so that an exception doesn't prevent finishedCallback from running.
                                        // The call site for this lambda should be responsible for catching any exceptions thrown by finishedCallback.
                                        notifyCallback(p::complete);
                                        finishedCallback.run();
                                    },
                                    wrappedErrorCallback),
                                wrappedErrorCallback),
                            wrappedErrorCallback));
                    }

                    for (Runnable r : requestAddedListeners)
                    {
                        r.run();
                    }
                },
                wrappedErrorCallback));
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
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        synchronized (requestList)
        {
            requestList.add(new CancellableRunnable(
                () -> tryRunBackground(() -> request.executeRequest(context), finishedCallback, errorCallback),
                errorCallback));
        }

        // Notify listeners
        for (Runnable r : requestAddedListeners)
        {
            r.run();
        }
    }

    @Override
    public final boolean addGraphicsRequest(@NotNull ProgressMonitoredGraphicsRequest request)
    {
        return addGraphicsRequest(request, () -> {}, e -> {});
    }

    @Override
    public final boolean addGraphicsRequest(@NotNull ProgressMonitoredGraphicsRequest request,
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        // Return early if another blocking request is already queued.
        // Otherwise, register this request as a blocking request.
        if (checkBlocked(request, errorCallback))
        {
            return false;
        }
        else
        {
            synchronized (requestList)
            {
                requestList.add(new CancellableRunnable(
                    () -> tryRun(() -> request.executeRequest(context, progressMonitor), finishedCallback, errorCallback),
                    throwable ->
                    {
                        clearBlockingRequest();
                        errorCallback.accept(throwable);
                    }));
            }

            // Notify listeners
            for (Runnable r : requestAddedListeners)
            {
                r.run();
            }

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
