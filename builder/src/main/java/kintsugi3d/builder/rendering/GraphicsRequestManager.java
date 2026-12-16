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
import kintsugi3d.gl.interactive.DefaultProgressMonitor;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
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
        try
        {
            errorCallback.accept(failure);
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
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        if (renderableManager.getMainRenderable() == null)
        {
            // Instance is currently null, wait for a load and then call this function again (recursive-ish)
            renderableManager.addMainRenderableLoadCallback(instance ->
                addBackgroundImageBasedGraphicsRequest(request, finishedCallback, errorCallback));
        }
        else
        {
            synchronized (requestList)
            {
                requestList.add(new CancellableRunnable(() ->
                {
                    // Check again for null, just in case
                    ImageBasedRenderable<ContextType> mainRenderable = renderableManager.getMainRenderable();
                    if (mainRenderable == null)
                    {
                        // Instance is currently null, wait for a load and then call this function again (recursive-ish)
                        renderableManager.addMainRenderableLoadCallback(instance ->
                            addBackgroundImageBasedGraphicsRequest(request, finishedCallback, errorCallback));
                    }
                    else
                    {
                        // Suppress warning about catching and not rethrowing AssertionError.
                        // The request should effectively be regarded a "sandbox" where a critical logic error
                        // should not result in the application terminating.
                        try
                        {
                            request.executeRequest(mainRenderable, new DefaultProgressMonitor());
                            notifyCallback(finishedCallback);
                        }
                        catch (UserCancellationException e)
                        {
                            logCancellation(e);
                            notifyCallback(errorCallback, e);
                        }
                        catch (Exception e)
                        {
                            logException(e);
                            notifyCallback(errorCallback, e);
                        }
                        catch (AssertionError e)
                        {
                            handleException(e);
                            notifyCallback(errorCallback, e);
                            throw e;
                        }
                    }
                }, errorCallback));
            }

            // Notify listeners
            for (Runnable r :  requestAddedListeners)
            {
                r.run();
            }
        }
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
        if (renderableManager.getMainRenderable() == null)
        {
            // Instance is currently null, wait for a load and then call this function again (recursive-ish)
            renderableManager.addMainRenderableLoadCallback(
                instance -> addImageBasedGraphicsRequest(request, finishedCallback, errorCallback));
            return false;
        }
        else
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
                return false;
            }
            else
            {
                synchronized (requestList)
                {
                    requestList.add(new CancellableRunnable(() ->
                    {
                        // Check again for null, just in case
                        ImageBasedRenderable<ContextType> mainRenderable = renderableManager.getMainRenderable();
                        if (mainRenderable == null)
                        {
                            // Clear blocking request so that it can be registered again on the reattempt.
                            currentBlockingRequest.set(null);

                            // Instance is currently null, wait for a load and then call this function again (recursive-ish)
                            renderableManager.addMainRenderableLoadCallback(instance ->
                                addImageBasedGraphicsRequest(request, finishedCallback, errorCallback));
                        }
                        else
                        {
                            // Suppress warning about catching and not rethrowing AssertionError.
                            // The request should effectively be regarded a "sandbox" where a critical logic error
                            // should not result in the application terminating.
                            try
                            {
                                progressMonitor.start();
                                request.executeRequest(mainRenderable, progressMonitor);
                                progressMonitor.complete();
                                notifyCallback(finishedCallback);
                            }
                            catch (UserCancellationException e)
                            {
                                handleCancellation(e);
                                notifyCallback(errorCallback, e);
                            }
                            catch (Exception e)
                            {
                                handleException(e);
                                notifyCallback(errorCallback, e);
                            }
                            catch (AssertionError e)
                            {
                                handleException(e);
                                notifyCallback(errorCallback, e);
                                throw e;
                            }
                            finally
                            {
                                currentBlockingRequest.set(null);
                            }
                        }
                    }, errorCallback));
                }

                // Notify listeners
                for (Runnable r : requestAddedListeners)
                {
                    r.run();
                }

                return true;
            }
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
        if (renderableManager.getMainRenderable() == null)
        {
            // Instance is currently null, wait for a load and then call this function again (recursive-ish)
            renderableManager.addMainRenderableLoadCallback(
                instance ->
                    addBackgroundTextureReplacementGraphicsRequest(request, finishedCallback, errorCallback));
        }
        else
        {
            synchronized (requestList)
            {
                requestList.add(new CancellableRunnable(() ->
                {
                    // Check again for null, just in case
                    ImageBasedRenderable<ContextType> mainRenderable = renderableManager.getMainRenderable();
                    if (mainRenderable == null)
                    {
                        // Instance is currently null, wait for a load and then call this function again (recursive-ish)
                        renderableManager.addMainRenderableLoadCallback(
                            instance ->
                                addBackgroundTextureReplacementGraphicsRequest(request, finishedCallback, errorCallback));
                    }
                    else
                    {
                        // Suppress warning about catching and not rethrowing AssertionError.
                        // The request should effectively be regarded a "sandbox" where a critical logic error
                        // should not result in the application terminating.
                        try
                        {
                            mainRenderable.getResources().replaceTextureResources(
                                request.executeRequest(mainRenderable, new DefaultProgressMonitor()));
                            notifyCallback(finishedCallback);
                        }
                        catch (UserCancellationException e)
                        {
                            logCancellation(e);
                            notifyCallback(errorCallback, e);
                        }
                        catch (Exception e)
                        {
                            logException(e);
                            notifyCallback(errorCallback, e);
                        }
                        catch (AssertionError e)
                        {
                            logException(e);
                            notifyCallback(errorCallback, e);
                            throw e;
                        }
                    }
                }, errorCallback));
            }

            // Notify listeners
            for (Runnable r :  requestAddedListeners)
            {
                r.run();
            }
        }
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
        if (renderableManager.getMainRenderable() == null)
        {
            // Instance is currently null, wait for a load and then call this function again (recursive-ish)
            renderableManager.addMainRenderableLoadCallback(instance ->
                addTextureReplacementGraphicsRequest(request, finishedCallback, errorCallback));
            return false;
        }
        else
        {
            // Return early if another blocking request is already queued.
            // Otherwise, register this request as a blocking request.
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
                return false;
            }
            else
            {
                synchronized (requestList)
                {
                    requestList.add(new CancellableRunnable(() ->
                    {
                        // Check again for null, just in case
                        ImageBasedRenderable<ContextType> mainRenderable = renderableManager.getMainRenderable();
                        if (mainRenderable == null)
                        {
                            // Clear blocking request so that it can be registered again on the reattempt.
                            currentBlockingRequest.set(null);

                            // Instance is currently null, wait for a load and then call this function again (recursive-ish)
                            renderableManager.addMainRenderableLoadCallback(instance ->
                                addTextureReplacementGraphicsRequest(request, finishedCallback, errorCallback));
                        }
                        else
                        {
                            // Suppress warning about catching and not rethrowing AssertionError.
                            // The request should effectively be regarded a "sandbox" where a critical logic error
                            // should not result in the application terminating.
                            try
                            {
                                progressMonitor.start();
                                mainRenderable.getResources().replaceTextureResources(request.executeRequest(mainRenderable, progressMonitor));
                                progressMonitor.complete();
                                notifyCallback(finishedCallback);
                            }
                            catch (UserCancellationException e)
                            {
                                handleCancellation(e);
                                notifyCallback(errorCallback, e);
                            }
                            catch (Exception e)
                            {
                                handleException(e);
                                notifyCallback(errorCallback, e);
                            }
                            catch (AssertionError e)
                            {
                                handleException(e);
                                notifyCallback(errorCallback, e);
                                throw e;
                            }
                            finally
                            {
                                currentBlockingRequest.set(null);
                            }
                        }
                    }, errorCallback));
                }

                for (Runnable r : requestAddedListeners)
                {
                    r.run();
                }

                return true;
            }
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
            requestList.add(new CancellableRunnable(() ->
            {
                // Suppress warning about catching and not rethrowing AssertionError.
                // The request should effectively be regarded a "sandbox" where a critical logic error
                // should not result in the application terminating.
                try
                {
                    request.executeRequest(context);
                    notifyCallback(finishedCallback);
                }
                catch (UserCancellationException e)
                {
                    logCancellation(e);
                    notifyCallback(errorCallback, e);
                }
                catch (Exception e)
                {
                    logException(e);
                    notifyCallback(errorCallback, e);
                }
                catch (AssertionError e)
                {
                    logException(e);
                    notifyCallback(errorCallback, e);
                    throw e;
                }
            }, errorCallback));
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
            return false;
        }
        else
        {
            synchronized (requestList)
            {
                requestList.add(new CancellableRunnable(() ->
                {
                    // Suppress warning about catching and not rethrowing AssertionError.
                    // The request should effectively be regarded a "sandbox" where a critical logic error
                    // should not result in the application terminating.
                    try
                    {
                        progressMonitor.start();
                        request.executeRequest(context, progressMonitor);
                        progressMonitor.complete();
                        notifyCallback(finishedCallback);
                    }
                    catch (UserCancellationException e)
                    {
                        handleCancellation(e);
                        notifyCallback(errorCallback, e);
                    }
                    catch (Exception e)
                    {
                        handleException(e);
                        notifyCallback(errorCallback, e);
                    }
                    catch (AssertionError e)
                    {
                        handleException(e);
                        notifyCallback(errorCallback, e);
                        throw e;
                    }
                    finally
                    {
                        currentBlockingRequest.set(null);
                    }
                }, errorCallback));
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

    private static final class CancellableRunnable implements Runnable
    {
        private final Runnable runnable;
        private final Consumer<Throwable> cancelCallback;

        CancellableRunnable(Runnable runnable, Consumer<Throwable> cancelCallback)
        {
            this.runnable = runnable;
            this.cancelCallback = cancelCallback;
        }

        @Override
        public void run()
        {
            runnable.run();
        }

        public void cancel()
        {
            cancelCallback.accept(new UserCancellationException("Request was cancelled before it was started."));
        }
    }
}
