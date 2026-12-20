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

public final class BlockingMonitorAuthority
{
    private static final Logger LOG = LoggerFactory.getLogger(BlockingMonitorAuthority.class);

    private static final BlockingMonitorAuthority INSTANCE = new BlockingMonitorAuthority();

    private final ProgressMonitorCollection baseMonitors = new ProgressMonitorCollection();
    private final ErrorLoggingProgressMonitor errorLoggingProgressMonitor = new ErrorLoggingProgressMonitor();
    private final AtomicReference<Object> currentBlockingRequest = new AtomicReference<>();

    private BlockingMonitorAuthority()
    {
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
    public @Nullable RequestBoundProgressMonitor tryStart(@NotNull Object requestHandle)
    {
        if (currentBlockingRequest.compareAndSet(null, requestHandle))
        {
            tryNotify(baseMonitors::start);
            return new RequestBoundProgressMonitor(this, requestHandle);
        }
        else
        {
            tryNotify(baseMonitors::blocked);
            return null;
        }
    }

    /**&
     * Reserves the blocking lock and immediately starts a process.
     * @param requestHandle
     * @return A progress monitor handle that can be used to complete the process.
     * @throws IllegalStateException If the lock could not be acquired.
     */
    public RequestBoundProgressMonitor start(@NotNull Object requestHandle)
    {
        RequestBoundProgressMonitor monitor = tryStart(requestHandle);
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
     * @param requestHandle
     * @return null If the lock could not be acquired, otherwise a progress monitor handle that can be used to complete the process.
     */
    public void tryStart(
        @NotNull Object requestHandle, @NotNull Consumer<RequestBoundProgressMonitor> startedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        RequestBoundProgressMonitor requestMonitor = ThrowingSupplier.tryGet(() -> start(requestHandle), errorCallback);
        startedCallback.accept(requestMonitor);
    }

    public void cancelComplete(UserCancellationException e, Object requestHandle)
    {
        errorLoggingProgressMonitor.cancelComplete(e);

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

    public void fail(Throwable e, Object requestHandle)
    {
        Throwable cause = e.getCause();
        if (cause instanceof UserCancellationException)
        {
            cancelComplete((UserCancellationException) cause, requestHandle);
        }
        else
        {
            errorLoggingProgressMonitor.fail(e);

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

    public void complete(Object requestHandle)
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

    private static void tryNotify(Runnable runnable)
    {
        ThrowingRunnable.tryRun(runnable::run, e -> LOG.error("Progress monitor operation failed.", e));
    }

    private void clearBlockingRequest(Object blockingRequest)
    {
        currentBlockingRequest.compareAndSet(blockingRequest, null);
    }

    public void allowUserCancellation() throws UserCancellationException
    {
        baseMonitors.allowUserCancellation();
    }

    public void setProcessName(String processName)
    {
        baseMonitors.setProcessName(processName);
    }

    public void setStageCount(int count)
    {
        baseMonitors.setStageCount(count);
    }

    public void setStage(int stage, String message)
    {
        baseMonitors.setStage(stage, message);
    }

    public void advanceStage(String message)
    {
        baseMonitors.advanceStage(message);
    }

    public void setFinishingUpText(String finishingUpText)
    {
        baseMonitors.setFinishingUpText(finishingUpText);
    }

    public void setMaxProgress(double maxProgress)
    {
        baseMonitors.setMaxProgress(maxProgress);
    }

    public void setProgress(double progress, String message)
    {
        baseMonitors.setProgress(progress, message);
    }

    public void warn(Throwable e)
    {
        baseMonitors.warn(e);
    }
}
