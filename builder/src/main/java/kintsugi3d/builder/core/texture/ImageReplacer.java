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

package kintsugi3d.builder.core.texture;

import kintsugi3d.builder.resources.project.texture.TextureResources;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.function.Consumer;

public abstract class ImageReplacer
{
    private final @NotNull TextureResources<?> resources;
    private final @NotNull File currentImage;
    private @Nullable File newImage;

    protected ImageReplacer(@NotNull TextureResources<?> resources, @NotNull File currentImage)
    {
        this.resources = resources;
        this.currentImage = currentImage;
        newImage = currentImage;
    }

    public abstract void replace(Consumer<Throwable> errorCallback) throws IOException;

    protected final @NotNull TextureResources<?> getResources()
    {
        return resources;
    }

    public final @NotNull File getCurrentImage()
    {
        return currentImage;
    }

    public final @Nullable File getNewImage()
    {
        return newImage;
    }

    public final void setNewImage(@Nullable File newImage)
    {
        this.newImage = newImage;
    }
}
