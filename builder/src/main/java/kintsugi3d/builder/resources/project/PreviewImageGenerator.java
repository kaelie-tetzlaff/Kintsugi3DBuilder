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

package kintsugi3d.builder.resources.project;

import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.gl.interactive.DefaultProgressMonitor;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class PreviewImageGenerator
{
    private final @NotNull ViewSet viewSet;
    private final @NotNull ProgressMonitor progressMonitor;

    private final AtomicInteger finishedCount = new AtomicInteger(0);
    private final AtomicInteger failedCount = new AtomicInteger(0);
    private final AtomicReference<UserCancellationException> cancelled = new AtomicReference<>(null);

    static @NotNull PreviewImageGenerator start(@NotNull ViewSet viewSet)
    {
        return start(viewSet, new DefaultProgressMonitor());
    }

    static @NotNull PreviewImageGenerator start(@NotNull ViewSet viewSet, @NotNull ProgressMonitor progressMonitor)
    {
        if (Objects.equals(viewSet.getRelativePreviewImagePathName(), viewSet.getRelativeFullResImagePathName()))
        {
            throw new IllegalStateException("Preview directory is the same as the full res directory; generating preview images would overwrite full resolution images.");
        }

        viewSet.getPreviewImageDirectory().mkdirs(); // Create preview directory
        new File(viewSet.getSupportingFilesDirectory(), "thumbnails").mkdirs(); // Create thumbnail directory

        progressMonitor.setMaxProgress(viewSet.getViewCount());

        return new PreviewImageGenerator(viewSet, progressMonitor);
    }

    private PreviewImageGenerator(@NotNull ViewSet viewSet, @NotNull ProgressMonitor progressMonitor)
    {
        this.viewSet = viewSet;
        this.progressMonitor = progressMonitor;
    }

    @NotNull PreviewImages forView(@NotNull View view)
    {
        return new PreviewImages(view, progressMonitor, finishedCount, failedCount);
    }

    @NotNull Collection<View> getViews()
    {
        // Includes both enabled and disabled views, all of which will have preview images generated.
        return viewSet.getViews();
    }

    void allowUserCancellation() throws UserCancellationException
    {
        try
        {
            progressMonitor.allowUserCancellation();
        }
        catch (UserCancellationException e)
        {
            cancelled.set(e); // forward exception to another thread
            throw e;
        }
    }

    void waitAndFinish() throws IOException, UserCancellationException
    {
        // Wait for all threads to finish
        while (cancelled.get() == null && finishedCount.get() + failedCount.get() < viewSet.getViewCount())
        {
            Thread.onSpinWait();
        }

        if (cancelled.get() != null)
        {
            throw cancelled.get();
        }
        else if (failedCount.get() > 0)
        {
            throwUndistortFailed(progressMonitor, failedCount.get());
        }
        else
        {
            // Generating preview images is now complete.
            // Go back to indeterminate progress until it starts to actually load for rendering
            progressMonitor.setMaxProgress(0.0);
        }
    }

    private static void throwUndistortFailed(@NotNull ProgressMonitor progressMonitor, int failedCount) throws IOException
    {
        IOException e = new IOException("Failed to undistort " + failedCount + " images");
        progressMonitor.warn(e);

        // Generating preview images partially failed, but we'll try to load the rest of the project.
        // Go back to indeterminate progress until it starts to actually load for rendering
        progressMonitor.setMaxProgress(0.0);

        throw e;
    }
}
