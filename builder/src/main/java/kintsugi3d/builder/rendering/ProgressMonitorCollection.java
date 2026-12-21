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
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;

class ProgressMonitorCollection implements StartableProgressMonitor
{
    private static final Logger LOG = LoggerFactory.getLogger(ProgressMonitorCollection.class);

    private final Collection<StartableProgressMonitor> subMonitors = new ArrayList<>(8);

    final void addSubMonitor(@NotNull StartableProgressMonitor monitor)
    {
        subMonitors.add(monitor);
    }

    @Override
    public final void allowUserCancellation() throws UserCancellationException
    {
        for (ProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.allowUserCancellation();
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while allowing user cancellation.", e);
            }
        }
    }

    @Override
    public final void cancelComplete(UserCancellationException e)
    {
        for (StartableProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.cancelComplete(e);
            }
            catch (RuntimeException|AssertionError e2)
            {
                LOG.error("Error occurred while notifying a monitor that process cancellation is complete.", e2);
            }
        }
    }

    @Override
    public final void start()
    {
        for (StartableProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.start();
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while notifying a monitor that a process started.", e);
            }
        }
    }

    @Override
    public final void setProcessName(String processName)
    {
        for (StartableProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.setProcessName(processName);
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while notifying a monitor of the current process name.", e);
            }
        }
    }

    @Override
    public final void setStageCount(int count)
    {
        for (ProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.setStageCount(count);
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while notifying a monitor of the current process's stage count.", e);
            }
        }
    }

    @Override
    public final void setStage(int stage, String message)
    {
        for (ProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.setStage(stage, message);
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while notifying a monitor of the current process's stage.", e);
            }
        }
    }

    @Override
    public final void advanceStage(String message)
    {
        for (ProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.advanceStage(message);
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while notifying a monitor that a process has advanced to the next stage.", e);
            }
        }
    }

    @Override
    public final void setMaxProgress(double maxProgress)
    {
        for (ProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.setMaxProgress(maxProgress);
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while notifying a monitor of the current process's maximum progress.", e);
            }
        }
    }

    @Override
    public final void setProgress(double progress, String message)
    {
        for (ProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.setProgress(progress, message);
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while notifying a monitor of the current process's progress.", e);
            }
        }
    }

    @Override
    public final void complete()
    {
        for (StartableProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.complete();
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while notifying a monitor that the current process is complete.", e);
            }
        }
    }

    @Override
    public final void fail(Throwable e)
    {
        for (StartableProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.fail(e);
            }
            catch (RuntimeException|AssertionError ex)
            {
                LOG.error("Error occurred while notifying a monitor that the current process has failed.", ex);
            }
        }
    }

    @Override
    public final void warn(Throwable e)
    {
        for (ProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.warn(e);
            }
            catch (RuntimeException|AssertionError ex)
            {
                LOG.error("Error occurred while notifying a monitor that the current process emitted a warning.", ex);
            }
        }
    }

    @Override
    public final void blocked()
    {
        for (StartableProgressMonitor monitor : subMonitors)
        {
            //noinspection ErrorNotRethrown
            try
            {
                monitor.blocked();
            }
            catch (RuntimeException|AssertionError e)
            {
                LOG.error("Error occurred while notifying a monitor that the current process is blocked.", e);
            }
        }
    }
}
