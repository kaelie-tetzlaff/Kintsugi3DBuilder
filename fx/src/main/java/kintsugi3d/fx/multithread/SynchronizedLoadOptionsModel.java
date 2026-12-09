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

package kintsugi3d.fx.multithread;

import kintsugi3d.builder.io.LoadOptionsModel;
import org.jetbrains.annotations.NotNull;

public class SynchronizedLoadOptionsModel implements LoadOptionsModel
{
    private final @NotNull NotNullSynchronizedValue<@NotNull Boolean> colorImagesRequested;
    private final @NotNull NotNullSynchronizedValue<@NotNull Boolean> mipmapsRequested;
    private final @NotNull NotNullSynchronizedValue<@NotNull Boolean> compressionRequested;
    private final @NotNull NotNullSynchronizedValue<@NotNull Boolean> alphaRequested;
    private final @NotNull NotNullSynchronizedValue<@NotNull Integer> maxLoadingThreads;
    private final @NotNull NotNullSynchronizedValue<@NotNull Boolean> depthImagesRequested;
    private final @NotNull NotNullSynchronizedValue<@NotNull Integer> depthImageWidth;
    private final @NotNull NotNullSynchronizedValue<@NotNull Integer> depthImageHeight;
    private final @NotNull NotNullSynchronizedValue<@NotNull Integer> previewImageWidth;
    private final @NotNull NotNullSynchronizedValue<@NotNull Integer> previewImageHeight;

    public SynchronizedLoadOptionsModel(@NotNull LoadOptionsModel baseModel)
    {
        colorImagesRequested = NotNullSynchronizedValue.createFromFunctions(baseModel::areColorImagesRequested, baseModel::setColorImagesRequested);
        mipmapsRequested = NotNullSynchronizedValue.createFromFunctions(baseModel::areMipmapsRequested, baseModel::setMipmapsRequested);
        compressionRequested = NotNullSynchronizedValue.createFromFunctions(baseModel::isCompressionRequested, baseModel::setCompressionRequested);
        alphaRequested = NotNullSynchronizedValue.createFromFunctions(baseModel::isAlphaRequested, baseModel::setAlphaRequested);
        maxLoadingThreads = NotNullSynchronizedValue.createFromFunctions(baseModel::getMaxLoadingThreads, baseModel::setMaxLoadingThreads);
        depthImagesRequested = NotNullSynchronizedValue.createFromFunctions(baseModel::areDepthImagesRequested, baseModel::setDepthImagesRequested);
        depthImageWidth = NotNullSynchronizedValue.createFromFunctions(baseModel::getDepthImageWidth, baseModel::setDepthImageWidth);
        depthImageHeight = NotNullSynchronizedValue.createFromFunctions(baseModel::getDepthImageHeight, baseModel::setDepthImageHeight);
        previewImageWidth = NotNullSynchronizedValue.createFromFunctions(baseModel::getPreviewImageWidth, baseModel::setPreviewImageWidth);
        previewImageHeight = NotNullSynchronizedValue.createFromFunctions(baseModel::getPreviewImageHeight, baseModel::setPreviewImageHeight);
    }

    @Override
    public final boolean areColorImagesRequested()
    {
        return colorImagesRequested.getValue();
    }

    @Override
    public final boolean areMipmapsRequested()
    {
        return mipmapsRequested.getValue();
    }

    @Override
    public final boolean isCompressionRequested()
    {
        return compressionRequested.getValue();
    }

    @Override
    public final boolean isAlphaRequested()
    {
        return alphaRequested.getValue();
    }

    @Override
    public final int getMaxLoadingThreads()
    {
        return maxLoadingThreads.getValue();
    }

    @Override
    public final boolean areDepthImagesRequested()
    {
        return depthImagesRequested.getValue();
    }

    @Override
    public final int getDepthImageWidth()
    {
        return depthImageWidth.getValue();
    }

    @Override
    public final int getDepthImageHeight()
    {
        return depthImageHeight.getValue();
    }

    @Override
    public final int getPreviewImageWidth()
    {
        return previewImageWidth.getValue();
    }

    @Override
    public final int getPreviewImageHeight()
    {
        return previewImageHeight.getValue();
    }

    @Override
    public final void setColorImagesRequested(boolean colorImagesRequested)
    {
        this.colorImagesRequested.setValue(colorImagesRequested);
    }

    @Override
    public final void setMipmapsRequested(boolean mipmapsRequested)
    {
        this.mipmapsRequested.setValue(mipmapsRequested);
    }

    @Override
    public final void setCompressionRequested(boolean compressionRequested)
    {
        this.compressionRequested.setValue(compressionRequested);
    }

    @Override
    public final void setAlphaRequested(boolean alphaRequested)
    {
        this.alphaRequested.setValue(alphaRequested);
    }

    @Override
    public final void setMaxLoadingThreads(int maxLoadingThreads)
    {
        this.maxLoadingThreads.setValue(maxLoadingThreads);
    }

    @Override
    public final void setDepthImagesRequested(boolean depthImagesRequested)
    {
        this.depthImagesRequested.setValue(depthImagesRequested);
    }

    @Override
    public final void setDepthImageWidth(int depthImageWidth)
    {
        this.depthImageWidth.setValue(depthImageWidth);
    }

    @Override
    public final void setDepthImageHeight(int depthImageHeight)
    {
        this.depthImageHeight.setValue(depthImageHeight);
    }

    @Override
    public final void setPreviewImageHeight(int previewImageHeight)
    {
        this.previewImageHeight.setValue(previewImageHeight);
    }

    @Override
    public final void setPreviewImageWidth(int previewImageWidth)
    {
        this.previewImageWidth.setValue(previewImageWidth);
    }
}
