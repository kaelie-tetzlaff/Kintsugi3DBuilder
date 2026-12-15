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

final class SampledImageGenerator implements CacheGenerator
{
    private final File sampledDir;
    private final @NotNull CacheableImage image;
    private final @NotNull BufferedImage sampled;

    SampledImageGenerator(File sampledDir, @NotNull CacheableImage image)
    {
        this.sampledDir = sampledDir;
        this.image = image;
        sampled = new BufferedImage(image.sampledSize, image.sampledSize, BufferedImage.TYPE_INT_ARGB);
    }

    @Override
    public void accept(@NotNull ImageBlock imageBlock)
    {
        // xRand < round(texture width * (xSample + 1) / sampled width)
        // xRand <= texture width * (xSample + 1) / sampled width - 0.5;
        // xSample >= (xRand + 0.5) * sampled width / texture width - 1
        // When i = 0: x = 0, xSampleStart should be 0 [ceil(0.5 * sampled width / texture width) - 1 = 1 - 1]
        // -------
        // xRand >= round(texture width * xSample / sampled width)
        // xRand > texture width * xSample / sampled width - 0.5;
        // xSample < (xRand + 0.5) * sampled width / texture width
        // xRand < xNext, therefore:
        // xSample < (xNext - 0.5) * sampled width / texture width
        // When i = sampled width - 1: xNext = texture width, xSampleEnd should be sampled width
        // [ceil((texture width - 0.5) * sampled width / texture width) = ceil(sampled width - 0.5 * sampled width / textured width)]
        int xSampleStart = (int) Math.ceil((imageBlock.x + 0.5) * (double) image.sampledSize / (double) image.textureWidth) - 1;
        int xSampleEnd = (int) Math.ceil((imageBlock.xNext - 0.5) * (double) image.sampledSize / (double) image.textureWidth);
        int ySampleStart = (int) Math.ceil((imageBlock.y + 0.5) * (double) image.sampledSize / (double) image.textureHeight) - 1;
        int ySampleEnd = (int) Math.ceil((imageBlock.yNext - 0.5) * (double) image.sampledSize / (double) image.textureHeight);

        // Fill in any pixels in the "sampled" image that come from this block,
        // using the pixel coordinates selected randomly earlier.
        for (int xSample = xSampleStart; xSample < xSampleEnd; xSample++)
        {
            for (int ySample = ySampleStart; ySample < ySampleEnd; ySample++)
            {
                // Copy the randomly selected pixel into the sampled image.
                IntVector2 coords = image.getSampledPixelCoords(xSample, ySample);

                // due to randomness, no guarantee that all coords are in this block
                if (coords.x >= imageBlock.x && coords.x < imageBlock.xNext && coords.y >= imageBlock.y && coords.y < imageBlock.yNext)
                {
                    // Make sure to account for the start of the block to avoid out-of-bounds indices after the first block
                    // Need to flip both the source and destination y-components (since the block image is already flipped,
                    // our coordinates are in non-flipped space, but we ultimately do want the sampled image to also be flipped).
                    sampled.setRGB(xSample, image.sampledSize - ySample - 1, imageBlock.getRGB(coords));
                }
            }
        }
    }

    @Override
    public void finish() throws IOException
    {
        ImageIO.write(sampled, "PNG", new File(sampledDir, image.filename));
    }
}
