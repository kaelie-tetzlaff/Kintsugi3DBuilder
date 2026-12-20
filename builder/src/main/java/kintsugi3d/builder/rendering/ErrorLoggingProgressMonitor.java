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

import kintsugi3d.gl.interactive.DefaultStartableProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class ErrorLoggingProgressMonitor extends DefaultStartableProgressMonitor
{
    private static final Logger LOG = LoggerFactory.getLogger(ErrorLoggingProgressMonitor.class);

    @Override
    public final void cancelComplete(UserCancellationException e)
    {
        LOG.info("The operation was cancelled.", e);
    }

    @Override
    public final void fail(@NotNull Throwable e)
    {
        Throwable cause = e.getCause();
        if (cause instanceof UserCancellationException)
        {
            cancelComplete((UserCancellationException) cause);
        }
        else
        {
            LOG.error("An error occurred during the operation.", e);
        }
    }
}