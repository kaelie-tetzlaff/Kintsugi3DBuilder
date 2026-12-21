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

package kintsugi3d.builder.resources.project.cache;

import kintsugi3d.gl.vecmath.IntVector2;
import org.jetbrains.annotations.NotNull;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

final class ImageBlock
{
    public final int i;
    public final int j;
    public final int x;
    public final int y;
    public final int xNext;
    public final int yNext;

    private final BufferedImage image;

    ImageBlock(int i, int j, int x, int y, int xNext, int yNext, BufferedImage image)
    {
        this.i = i;
        this.j = j;
        this.x = x;
        this.y = y;
        this.xNext = xNext;
        this.yNext = yNext;
        this.image = image;
    }

    /**
     *
     * @param relativeFlippedCoords Relative to block start; will be flipped on the y-axis.
     * @return
     */
    int getRGB(@NotNull IntVector2 relativeFlippedCoords)
    {
        // Make sure to account for the start of the block to avoid out-of-bounds indices after the first block
        // Need to flip both the source and destination y-components (since the block image is already flipped,
        // our coordinates are in non-flipped space, but we ultimately do want the sampled image to also be flipped).
        int width = yNext - y;
        return image.getRGB(relativeFlippedCoords.x - x, width - (relativeFlippedCoords.y - y) - 1);
    }

    /**
     * Write the block image out to disk
     *
     * @param formatName
     * @param outFile
     * @throws IOException
     */
    void writeBlockImage(@NotNull String formatName, @NotNull File outFile) throws IOException
    {
        ImageIO.write(image, formatName, outFile);
    }
}
