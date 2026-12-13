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

package kintsugi3d.builder.fit.settings;

import kintsugi3d.builder.core.texture.TextureResolution;
import kintsugi3d.builder.resources.project.cache.ImageCacheSettings;
import org.jetbrains.annotations.NotNull;

import java.io.File;

public class SpecularFitSettings implements ReadonlySpecularFitSettings
{
    private final @NotNull TextureResolution textureResolution;
    private final NormalOptimizationSettings normalOptimizationSettings = new NormalOptimizationSettings();
    private final ReconstructionSettings reconstructionSettings = new ReconstructionSettings();
    private final ImageCacheSettings imageCacheSettings = new ImageCacheSettings();
    private final ExportSettings exportSettings = new ExportSettings();
    //TODO Merge project and global preferences and attach to request

    private double convergenceTolerance = 0.00001;
    private double preliminaryConvergenceTolerance = 0.01;

    private boolean smithMaskingShadowingEnabled = true;
    private boolean shouldIncludeConstantTerm;

    private File priorSolutionDirectory;

    /**
     * Constructs an object to hold the settings for specular texture fitting.
     * @param width The width, in pixels, of the textures to be generated.
     * @param height The height, in pixels, of the textures to be generated.
     */
    public SpecularFitSettings(int width, int height, int sampledSize, int subdivSize)
    {
        textureResolution = new TextureResolution(width, height);

        imageCacheSettings.setTextureWidth(textureResolution.width);
        imageCacheSettings.setTextureHeight(textureResolution.height);
        imageCacheSettings.setTextureSubdiv( // TODO expose this in the interface
            (int)Math.ceil((double)Math.max(textureResolution.width, textureResolution.height) / (double)subdivSize));
        imageCacheSettings.setSampledSize(sampledSize); // TODO expose this in the interface
    }

    @Override
    public final @NotNull TextureResolution getTextureResolution()
    {
        return textureResolution;
    }

    @Override
    public final @NotNull NormalOptimizationSettings getNormalOptimizationSettings()
    {
        return normalOptimizationSettings;
    }

    @Override
    public final @NotNull ImageCacheSettings getImageCacheSettings()
    {
        return imageCacheSettings;
    }

    @Override
    public final @NotNull ReconstructionSettings getReconstructionSettings()
    {
        return reconstructionSettings;
    }

    @Override
    public final @NotNull ExportSettings getExportSettings()
    {
        return exportSettings;
    }

    @Override
    public final double getConvergenceTolerance()
    {
        return convergenceTolerance;
    }

    /**
     * Sets the convergence tolerance used to determine whether the Levenberg-Marquardt algorithm for optimizing
     * the normal map has converged.
     * @param convergenceTolerance
     */
    public final void setConvergenceTolerance(double convergenceTolerance)
    {
        if (convergenceTolerance < 0)
        {
            throw new IllegalArgumentException("Convergence tolerance must not be less than zero.");
        }

        this.convergenceTolerance = convergenceTolerance;
    }

    @Override
    public final double getPreliminaryConvergenceTolerance()
    {
        return preliminaryConvergenceTolerance;
    }

    /**
     * Sets the convergence tolerance used to determine whether the Levenberg-Marquardt algorithm for optimizing
     * the normal map has converged.
     * @param preliminaryConvergenceTolerance
     */
    public final void setPreliminaryConvergenceTolerance(double preliminaryConvergenceTolerance)
    {
        if (preliminaryConvergenceTolerance < 0)
        {
            throw new IllegalArgumentException("Convergence tolerance must not be less than zero.");
        }

        this.preliminaryConvergenceTolerance = preliminaryConvergenceTolerance;
    }

    @Override
    public final boolean isSmithMaskingShadowingEnabled()
    {
        return smithMaskingShadowingEnabled;
    }

    /**
     * Whether or not to use height-correlated Smith for masking / shadowing.  Default is true.
     * @param smithMaskingShadowingEnabled
     */
    public final void setSmithMaskingShadowingEnabled(boolean smithMaskingShadowingEnabled)
    {
        this.smithMaskingShadowingEnabled = smithMaskingShadowingEnabled;
    }

    @Override
    public final boolean shouldIncludeConstantTerm()
    {
        return shouldIncludeConstantTerm;
    }

    public final void setShouldIncludeConstantTerm(boolean shouldIncludeConstantTerm)
    {
        this.shouldIncludeConstantTerm = shouldIncludeConstantTerm;
    }

    @Override
    public final File getPriorSolutionDirectory()
    {
        return priorSolutionDirectory;
    }

    /**
     * Sets the directory from which to load a prior solution
     * @param priorSolutionDirectory
     */
    public final void setPriorSolutionDirectory(File priorSolutionDirectory)
    {
        this.priorSolutionDirectory = priorSolutionDirectory;
    }
}
