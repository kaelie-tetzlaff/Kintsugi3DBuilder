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

import kintsugi3d.builder.io.TextureLoadOptions;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.core.ManagedResource;
import kintsugi3d.gl.geometry.GeometryTextures;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

public class TextureBlockResourceFactory<ContextType extends Context<ContextType>> implements ManagedResource
{
    private static final Logger LOG = LoggerFactory.getLogger(TextureBlockResourceFactory.class);

    private final @NotNull ImageCache<ContextType> imageCache;
    private final @NotNull GraphicsResourcesCommon<ContextType> commonResources;
    private final @NotNull GeometryTextures<ContextType> fullGeometryTextures;

    TextureBlockResourceFactory(@NotNull GraphicsResourcesCommon<ContextType> commonResources, @NotNull ImageCache<ContextType> imageCache)
    {
        this.imageCache = imageCache;
        this.commonResources = commonResources;

        fullGeometryTextures = commonResources.getGeometryResources()
            .createGeometryFramebuffer(imageCache.getSettings().getTextureWidth(), imageCache.getSettings().getTextureHeight());
    }

    public final GraphicsResourcesTextureSpace<ContextType> createBlockResources(int i, int j, @NotNull ProgressMonitor monitor)
        throws IOException, UserCancellationException
    {
        return imageCache.createWithRetryAfterCacheRebuild(
            () ->
            {
                TextureLoadOptions loadOptions = new TextureLoadOptions();
                loadOptions.setLinearFilteringRequested(false);
                loadOptions.setMipmapsRequested(false);
                loadOptions.setCompressionRequested(false);

                int x = imageCache.getSettings().getBlockStartX(i);
                int y = imageCache.getSettings().getBlockStartY(j);
                int width = imageCache.getSettings().getBlockStartX(i + 1) - x;
                int height = imageCache.getSettings().getBlockStartY(j + 1) - y;

                return GraphicsResourcesTextureSpace.createWithOwnedCommonResources(
                    commonResources.crop(x, y, width, height),
                    () -> fullGeometryTextures.createViewportCopy(x, y, width, height),
                    imageCache.getBlockDirectory(i, j), loadOptions, width, height, monitor);
            },
            monitor);
    }

    @Override
    public final void close()
    {
        fullGeometryTextures.close();
    }
}
