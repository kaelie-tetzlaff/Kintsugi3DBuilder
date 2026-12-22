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

import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.StartableProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import kintsugi3d.util.ThrowingRunnable;
import kintsugi3d.util.ThrowingSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Manages blocking requests that should not run simultaneously and provides progress monitors to those requests
 * that are bound to a specific request reference.
 * At any given time there may be a single blocking request, and a single staged request.
 * When a blocking request terminates, it immediately hands of to a staged request if it exists.
 */
public final class BlockingMonitorAuthority
{
    private static final Logger LOG = LoggerFactory.getLogger(BlockingMonitorAuthority.class);

    private static final BlockingMonitorAuthority INSTANCE = new BlockingMonitorAuthority();

    private final ProgressMonitorCollection baseMonitors = new ProgressMonitorCollection();
    private final CancellationMonitor cancellationMonitor = new CancellationMonitor();
    private final AtomicReference<Object> currentBlockingRequest = new AtomicReference<>();

    private final AtomicReference<Consumer<ProgressMonitor>> stagedRequest = new AtomicReference<>();
    private final AtomicReference<Consumer<Throwable>> stagedErrorCallback = new AtomicReference<>();

    private BlockingMonitorAuthority()
    {
        baseMonitors.addSubMonitor(cancellationMonitor);
        baseMonitors.addSubMonitor(new ErrorLoggingProgressMonitor());
    }

    public static @NotNull BlockingMonitorAuthority getInstance()
    {
        return INSTANCE;
    }

    public void addSubMonitor(@NotNull StartableProgressMonitor monitor)
    {
        baseMonitors.addSubMonitor(monitor);
    }

    public boolean hasBlockingRequest()
    {
        return currentBlockingRequest.get() != null;
    }

    /**
     * Attempts to reserve the blocking lock and immediately start a process.
     * @param requestHandle
     * @return null If the lock could not be acquired, otherwise a progress monitor handle that can be used to complete the process.
     */
    public @Nullable ProgressMonitor tryStart(@NotNull Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            if (currentBlockingRequest.compareAndSet(null, requestHandle))
            {
                return startRequestMonitor(requestHandle);
            }
        }

        // else
        tryNotify(baseMonitors::blocked);
        return null;
    }

    private @NotNull RequestBoundProgressMonitor startRequestMonitor(@NotNull Object requestHandle)
    {
        tryNotify(baseMonitors::start);
        return new RequestBoundProgressMonitor(this, requestHandle);
    }

    /**&
     * Reserves the blocking lock and immediately starts a process.
     * @param requestHandle
     * @return A progress monitor handle that can be used to complete the process.
     * @throws IllegalStateException If the lock could not be acquired.
     */
    public @NotNull ProgressMonitor start(@NotNull Object requestHandle)
    {
        ProgressMonitor monitor = tryStart(requestHandle);
        if (monitor == null)
        {
            throw new IllegalStateException("A blocking request is already in progress.");
        }
        else
        {
            return monitor;
        }
    }

    /**&
     * Reserves the blocking lock and immediately starts a process.
     * @return null If the lock could not be acquired, otherwise a progress monitor handle that can be used to complete the process.
     */
    public void tryStart(@NotNull Consumer<ProgressMonitor> request, @NotNull Consumer<Throwable> errorCallback)
    {
        ProgressMonitor requestMonitor = ThrowingSupplier.tryGet(() -> start(request), errorCallback);
        if (requestMonitor != null)
        {
            request.accept(requestMonitor);
        }
    }

    /**
     * Tries to immediately reserve the blocking lock and start a process.
     * If another blocking request is currently in progress, stages a request to run immediately
     * when the current blocking request is canceled, fails, or completes successfully.
     * The blocking lock will be handed off synchronously so that it cannot be intercepted by another request racing for it.
     * If the current request is later canceled by requestCancellation, the staged request specified via this method
     * will also be canceled and errorCallback will be invoked with a UserCancellationException (the request body never runs).
     * Only one request can be staged at a time.  If another request is staged before this request is run, this request will be canceled.
     * No assumptions should be made that the state of the app will be retained from when this is invoked to when the request is run.
     * In particular, if the blocking request is a project being loaded, a project that appeared as open at staging time
     * may be closed due to load cancellation when the staged request actually runs.
     * @param request
     * @param errorCallback
     * @param cancelCurrentRequest If true, the current blocking request will be canceled.
     *                      If false, the current blocking request will continue to run until it completes or fails
     *                      (or is canceled external to this method call).
     */
    public void startOrStage(@NotNull Consumer<ProgressMonitor> request, @NotNull Consumer<Throwable> errorCallback, boolean cancelCurrentRequest)
    {
        ProgressMonitor requestMonitor;
        synchronized (currentBlockingRequest)
        {
            // See if we can just start immediately.
            if (currentBlockingRequest.compareAndSet(null, request))
            {
                requestMonitor = startRequestMonitor(request);
            }
            else
            {
                stagedRequest.set(request);
                supercedeErrorCallback(errorCallback);

                if (cancelCurrentRequest)
                {
                    // Request cancellation.  We've already registered the request as waiting so it can run as soon as
                    // the request is canceled, fails, or completes successfully.
                    cancellationMonitor.requestCancellation();
                }

                return;
            }
        }

        // Only if the request successfully started synchronously.
        request.accept(requestMonitor);
    }

    private void supercedeErrorCallback(@Nullable Consumer<Throwable> errorCallback)
    {
        Consumer<Throwable> prevWaitingErrorCallback = stagedErrorCallback.getAndSet(errorCallback);
        if (prevWaitingErrorCallback != null) // Replacing another waiting request
        {
            prevWaitingErrorCallback.accept(new UserCancellationException());
        }
    }

    /**
     * Does not cancel any staged request that was staged to have the blocking lock handed off synchronously.
     * If a staged request already exists (and thus cancellation is already pending), this method is effectively a no-op.
     * @param cancelCallback
     */
    public void requestBlockingCancellation(@NotNull Runnable cancelCallback)
    {
        synchronized (currentBlockingRequest)
        {
            cancellationMonitor.requestCancellation(cancelCallback);
        }
    }

    /**
     * Does not cancel any staged request that was staged to have the blocking lock handed off synchronously.
     * If a staged request already exists (and thus cancellation is already pending), this method is effectively a no-op.
     */
    public void requestBlockingCancellation()
    {
        synchronized (currentBlockingRequest)
        {
            cancellationMonitor.requestCancellation();
        }
    }

    /**
     * Also cancels any staged request that was staged to have the blocking lock handed off synchronously.
     * @param cancelCallback
     */
    public void requestBlockingAndStagedCancellation(@NotNull Runnable cancelCallback)
    {
        synchronized (currentBlockingRequest)
        {
            stagedRequest.set(null);
            supercedeErrorCallback(null);

            // Request cancellation.  We've already registered the request as waiting so it can run as soon as
            // the request is canceled, fails, or completes successfully.
            cancellationMonitor.requestCancellation(cancelCallback);
        }
    }

    /**
     * Also cancels any waiting request that was staged to have the blocking lock handed off synchronously.
     */
    public void requestBlockingAndStagedCancellation()
    {
        synchronized (currentBlockingRequest)
        {
            stagedRequest.set(null);
            supercedeErrorCallback(null);

            cancellationMonitor.requestCancellation();
        }
    }

    void cancelComplete(UserCancellationException e, Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            // Reference equality is the most robust identity in case a request object has overridden equals()
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                tryNotify(() -> baseMonitors.cancelComplete(e));
                clearBlockingRequest(requestHandle);
            }
            else
            {
                LOG.warn("A blocking request was cancelled when it was no longer the current blocking request.");
            }
        }
    }

    void fail(@NotNull Throwable e, Object requestHandle)
    {
        Throwable cause = e.getCause();
        if (cause instanceof UserCancellationException)
        {
            cancelComplete((UserCancellationException) cause, requestHandle);
        }
        else
        {
            synchronized (currentBlockingRequest)
            {
                // Reference equality is the most robust identity in case a request object has overridden equals()
                //noinspection ObjectEquality
                if (currentBlockingRequest.get() == requestHandle)
                {
                    tryNotify(() -> baseMonitors.fail(e));
                    clearBlockingRequest(requestHandle);
                }
                else
                {
                    LOG.warn("A blocking request failed when it was no longer the current blocking request.");
                }
            }
        }
    }

    void complete(Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            // Reference equality is the most robust identity in case a request object has overridden equals()
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                // Wrap progressMonitor::complete so that an exception doesn't prevent finishedCallback from running.
                tryNotify(baseMonitors::complete);
                clearBlockingRequest(requestHandle);
            }
            else
            {
                LOG.warn("A blocking request completed when it was no longer the current blocking request.");
            }
        }
    }

    private static void tryNotify(@NotNull Runnable runnable)
    {
        ThrowingRunnable.tryRun(runnable::run, e -> LOG.error("Progress monitor operation failed.", e));
    }

    private void clearBlockingRequest(Object blockingRequest)
    {
        Consumer<ProgressMonitor> nextRequest;
        Consumer<Throwable> nextErrorCallback;
        synchronized (currentBlockingRequest)
        {
            nextRequest = stagedRequest.get();
            nextErrorCallback = stagedErrorCallback.get();
            currentBlockingRequest.compareAndSet(blockingRequest, nextRequest);
            stagedRequest.set(null);
            stagedErrorCallback.set(null);
        }

        if (nextRequest != null)
        {
            ProgressMonitor requestMonitor = startRequestMonitor(nextRequest);

            // Use runNowOrLater to standardize that the request runs on the rendering thread.
            // (It can of course spawn its own thread if it is desired for the work to not block the rendering thread.)
            Rendering.runNowOrLater(() -> nextRequest.accept(requestMonitor), () -> {},
                e ->
                {
                    if (e instanceof UserCancellationException)
                    {
                        requestMonitor.cancelComplete((UserCancellationException) e);
                    }
                    else
                    {
                        requestMonitor.fail(e);
                    }
                    nextErrorCallback.accept(e);
                });
        }
    }

    void allowUserCancellation(Object requestHandle) throws UserCancellationException
    {
        synchronized (currentBlockingRequest)
        {
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                baseMonitors.allowUserCancellation();
            }
            else
            {
                LOG.warn("A blocking request attepted to allow user cancellation when it was no longer the current blocking request.");
            }
        }
    }

    void setProcessName(String processName, Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                baseMonitors.setProcessName(processName);
            }
            else
            {
                LOG.warn("A blocking request attepted to set the process name when it was no longer the current blocking request.");
            }
        }
    }

    void setStageCount(int count, Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                baseMonitors.setStageCount(count);
            }
            else
            {
                LOG.warn("A blocking request attepted to set the stage count when it was no longer the current blocking request.");
            }
        }
    }

    void setStage(int stage, String message, Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                baseMonitors.setStage(stage, message);
            }
            else
            {
                LOG.warn("A blocking request attepted to set the stage index when it was no longer the current blocking request.");
            }
        }
    }

    void advanceStage(String message, Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                baseMonitors.advanceStage(message);
            }
            else
            {
                LOG.warn("A blocking request attepted to advance stage when it was no longer the current blocking request.");
            }
        }
    }

    void setFinishingUpText(String finishingUpText, Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                baseMonitors.setFinishingUpText(finishingUpText);
            }
            else
            {
                LOG.warn("A blocking request attepted to set finishing up text when it was no longer the current blocking request.");
            }
        }
    }

    void setMaxProgress(double maxProgress, Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                baseMonitors.setMaxProgress(maxProgress);
            }
            else
            {
                LOG.warn("A blocking request attepted to set max progress when it was no longer the current blocking request.");
            }
        }
    }

    void setProgress(double progress, String message, Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                baseMonitors.setProgress(progress, message);
            }
            else
            {
                LOG.warn("A blocking request attepted to set progress when it was no longer the current blocking request.");
            }
        }
    }

    void warn(Throwable e, Object requestHandle)
    {
        synchronized (currentBlockingRequest)
        {
            //noinspection ObjectEquality
            if (currentBlockingRequest.get() == requestHandle)
            {
                baseMonitors.warn(e);
            }
            else
            {
                LOG.warn("A blocking request attepted to emit a warning when it was no longer the current blocking request.");
            }
        }
    }
}
