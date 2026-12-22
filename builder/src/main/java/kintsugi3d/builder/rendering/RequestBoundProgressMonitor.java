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
import kintsugi3d.gl.interactive.UserCancellationException;
import org.jetbrains.annotations.NotNull;

public class RequestBoundProgressMonitor implements ProgressMonitor
{
    private final BlockingMonitorAuthority blockingMonitor;
    private final Object requestHandle;

    RequestBoundProgressMonitor(BlockingMonitorAuthority blockingMonitor, Object requestHandle)
    {
        this.blockingMonitor = blockingMonitor;
        this.requestHandle = requestHandle;
    }

    @Override
    public final void cancelComplete(UserCancellationException e)
    {
        blockingMonitor.cancelComplete(e, requestHandle);
    }

    @Override
    public final void fail(@NotNull Throwable e)
    {
        blockingMonitor.fail(e, requestHandle);
    }

    @Override
    public final void complete()
    {
        blockingMonitor.complete(requestHandle);
    }

    @Override
    public final void allowUserCancellation() throws UserCancellationException
    {
        blockingMonitor.allowUserCancellation(requestHandle);
    }

    @Override
    public final void setProcessName(String processName)
    {
        blockingMonitor.setProcessName(processName, requestHandle);
    }

    @Override
    public final void setStageCount(int count)
    {
        blockingMonitor.setStageCount(count, requestHandle);
    }

    @Override
    public final void setStage(int stage, String message)
    {
        blockingMonitor.setStage(stage, message, requestHandle);
    }

    @Override
    public final void advanceStage(String message)
    {
        blockingMonitor.advanceStage(message, requestHandle);
    }

    @Override
    public final void setFinishingUpText(String finishingUpText)
    {
        blockingMonitor.setFinishingUpText(finishingUpText, requestHandle);
    }

    @Override
    public final void setMaxProgress(double maxProgress)
    {
        blockingMonitor.setMaxProgress(maxProgress, requestHandle);
    }

    @Override
    public final void setProgress(double progress, String message)
    {
        blockingMonitor.setProgress(progress, message, requestHandle);
    }

    @Override
    public final void warn(Throwable e)
    {
        blockingMonitor.warn(e, requestHandle);
    }

}
