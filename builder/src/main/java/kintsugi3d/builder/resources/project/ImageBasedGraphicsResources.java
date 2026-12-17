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

import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.resources.project.texture.TextureResources;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.core.ManagedResource;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

public interface ImageBasedGraphicsResources<ContextType extends Context<ContextType>>
    extends ManagedResource, ReadonlyImageBasedGraphicsResources<ContextType>
{
    @Override
    @NotNull
    ViewSet getViewSet();

    @Override
    TextureResources<ContextType> getTextureResources();

    /**
     * Replace the specular material resources (textures); releasing the old resources if they were present
     * @param textureResources The new resources / textures
     * @param finishedCallback A callback that will be called when the replacement is complete
     *                         (even if post-replacement operations like launching the Viewer fail)
     * @param errorCallback A callback that will be called if an error occurs during the replacement
     */
    void replaceTextureResources(
        TextureResources<ContextType> textureResources, Runnable finishedCallback, @NotNull Consumer<@NotNull Throwable> errorCallback);
}
