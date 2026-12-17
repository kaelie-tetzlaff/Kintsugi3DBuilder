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

    private void handleCancellation(UserCancellationException e, Object requestHandle)
    {
        logCancellation(e);

        synchronized (currentBlockingRequest)
        {
            // Reference equality is the most robust identity in case a request object has overridden equals()
            //noinspection ObjectEquality
            if (currentBlockingRequest == requestHandle)
            {
                notifyCallback(() -> progressMonitor.cancelComplete(e));
                clearBlockingRequest(requestHandle);
            }
            else
            {
                LOG.warn("A blocking request was cancelled when it was no longer the current blocking request.");
            }
        }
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

    private void handleException(@NotNull Throwable e, Object requestHandle)
    {
        Throwable cause = e.getCause();
        if (cause instanceof UserCancellationException)
        {
            handleCancellation((UserCancellationException) cause, requestHandle);
        }
        else
        {
            logException(e);

            synchronized (currentBlockingRequest)
            {
                // Reference equality is the most robust identity in case a request object has overridden equals()
                //noinspection ObjectEquality
                if (currentBlockingRequest.get() == requestHandle)
                {
                    notifyCallback(() -> progressMonitor.fail(e));
                    clearBlockingRequest(requestHandle);
                }
                else
                {
                    LOG.warn("A blocking request failed when it was no longer the current blocking request.");
                }
            }
        }
    }

    private void handleSuccess(Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            // Reference equality is the most robust identity in case a request object has overridden equals()
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                // Wrap progressMonitor::complete so that an exception doesn't prevent finishedCallback from running.
                notifyCallback(progressMonitor::complete);
                clearBlockingRequest(requestHandle);
            }
            else
            {
                LOG.warn("A blocking request completed when it was no longer the current blocking request.");
            }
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

    private void tryRun(Object requestHandle, ThrowingRunnable runnable, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        // Suppress warning about catching and not rethrowing AssertionError.
        // The request should effectively be regarded a "sandbox" where a critical logic error
        // should not result in the application terminating.
        try
        {
            progressMonitor.start();
            runnable.run();
        }
        catch (UserCancellationException e)
        {
            handleCancellation(e, requestHandle);
            notifyCallback(errorCallback, e);
            return;
        }
        catch (Exception e)
        {
            handleException(e, requestHandle);
            notifyCallback(errorCallback, e);
            return;
        }
        catch (AssertionError e)
        {
            handleException(e, requestHandle);
            notifyCallback(errorCallback, e);
            throw e;
        }

        // Due to early returns on exception cases, handleSuccess and finishedCallback should only run on success.
        handleSuccess(requestHandle);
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
        Object requestHandle, ThrowingSupplier<TextureResources<ContextType>> supplier, Consumer<TextureResources<ContextType>> consumer,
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
        }
        catch (UserCancellationException e)
        {
            handleCancellation(e, requestHandle);
            notifyCallback(errorCallback, e);
            return;
        }
        catch (Exception e)
        {
            handleException(e, requestHandle);
            notifyCallback(errorCallback, e);
            return;
        }
        catch (AssertionError e)
        {
            handleException(e, requestHandle);
            notifyCallback(errorCallback, e);
            throw e;
        }

        // Don't clear blocking request yet -- that's the responsibility of the consumer.

        // Due to early returns on exception cases, consumer should only run on success.
        // Treat the consumer as any other callback in that we will catch exceptions but won't fire errorCallback.
        // If errorCallback is appropriate, that decision is delegated to the consumer.
        notifyCallback(() -> consumer.accept(result));
    }

    /**
     * Returns true if another blocking request is already queued.
     * Otherwise, return false and register this request as a blocking request.
     * @param request
     * @return
     */
    private boolean checkBlocked(@NotNull Object request, Consumer<Throwable> errorCallback)
    {
        if (currentBlockingRequest.compareAndSet(null, request))
        {
            return false;
        }
        else
        {
            notifyCallback(progressMonitor::blocked);
            notifyCallback(errorCallback, new IllegalStateException("Another graphics request is in progress."));
            return true;
        }
    }

    private void clearBlockingRequest(Object blockingRequest)
    {
        currentBlockingRequest.compareAndSet(blockingRequest, null);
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

    private void wrapErrorCallback(Object requestHandle, Consumer<Throwable> errorCallback, Throwable throwable)
    {
        if (throwable instanceof UserCancellationException)
        {
            handleCancellation((UserCancellationException) throwable, requestHandle);
        }
        else
        {
            handleException(throwable, requestHandle);
        }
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
            Consumer<Throwable> wrappedErrorCallback = throwable -> wrapErrorCallback(request, errorCallback, throwable);
            return renderableManager.tryRunNowOtherwiseWhenLoaded(new CancellableConsumer<>(
                mainRenderable ->
                {
                    synchronized (requestList)
                    {
                        requestList.add(new CancellableRunnable(
                            () -> tryRun(request, () -> request.executeRequest(mainRenderable, progressMonitor), finishedCallback, errorCallback),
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
            Consumer<Throwable> wrappedErrorCallback = throwable -> wrapErrorCallback(request, errorCallback, throwable);

            return renderableManager.tryRunNowOtherwiseWhenLoaded(new CancellableConsumer<>(
                mainRenderable ->
                {
                    synchronized (requestList)
                    {
                        requestList.add(new CancellableRunnable(
                            () -> tryReplaceTextures(request,
                                () -> request.executeRequest(mainRenderable, progressMonitor),
                                textures -> mainRenderable.getResources().replaceTextureResources(
                                    textures,
                                    () ->
                                    {
                                        handleSuccess(request);

                                        // The call site for this lambda should be responsible for catching any exceptions thrown by finishedCallback.
                                        finishedCallback.run();
                                    },
                                    // We do need to wrap the error callback passed to replaceTextureResources
                                    // to make sure that the blocking request is cleared and the progress monitor is notified
                                    // when saving textures finishes (successfully or with cancellation / error).
                                    wrappedErrorCallback),
                                // tryReplaceTextures handles progressMonitor and blocking request itself on an exception,
                                // so we want to just use the original errorCallback.
                                errorCallback),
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
                    () -> tryRun(request, () -> request.executeRequest(context, progressMonitor), finishedCallback, errorCallback),
                    throwable -> wrapErrorCallback(request, errorCallback, throwable)));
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
