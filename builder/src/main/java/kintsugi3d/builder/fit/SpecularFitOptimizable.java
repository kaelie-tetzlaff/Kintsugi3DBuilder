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

package kintsugi3d.builder.fit;

import kintsugi3d.builder.core.texture.StandardTexture;
import kintsugi3d.builder.core.texture.TextureInfo;
import kintsugi3d.builder.core.texture.TextureResolution;
import kintsugi3d.builder.fit.decomposition.*;
import kintsugi3d.builder.fit.finalize.FinalDiffuseOptimization;
import kintsugi3d.builder.fit.normal.NormalOptimization;
import kintsugi3d.builder.fit.roughness.RoughnessOptimization;
import kintsugi3d.builder.fit.settings.ReadonlyBasisOptimizationSettings;
import kintsugi3d.builder.fit.settings.ReadonlyNormalOptimizationSettings;
import kintsugi3d.builder.resources.project.texture.ReadonlyTextureResources;
import kintsugi3d.builder.resources.project.texture.ReadonlyTextureResourcesBase;
import kintsugi3d.builder.resources.project.texture.ReadonlyTextureSet;
import kintsugi3d.builder.resources.project.texture.TextureResources;
import kintsugi3d.gl.core.*;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.ShaderProgramFactory;
import kintsugi3d.gl.interactive.ShaderResources;
import kintsugi3d.gl.interactive.UserCancellationException;
import kintsugi3d.gl.stream.GraphicsStream;
import kintsugi3d.gl.stream.GraphicsStreamResource;
import kintsugi3d.gl.util.ColorList;
import kintsugi3d.optimization.ReadonlyErrorReport;
import kintsugi3d.optimization.ShaderBasedErrorCalculator;
import kintsugi3d.optimization.function.GeneralizedSmoothStepBasis;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * A class that bundles all of the GPU resources for representing a final specular fit solution.
 * @param <ContextType>
 */
public final class SpecularFitOptimizable<ContextType extends Context<ContextType>>
    extends ReadonlyTextureResourcesBase<ContextType> implements ManagedResource
{
    private static final Logger LOG = LoggerFactory.getLogger(SpecularFitOptimizable.class);

    private final @NotNull ContextType context;

    private final @NotNull ShaderResources<ContextType> resources;
    private final @NotNull TextureResolution textureResolution;

    private final @NotNull FinalDiffuseOptimization<ContextType> diffuseOptimization;
    private final @NotNull NormalOptimization<ContextType> normalOptimization;

    private final @NotNull ShaderBasedErrorCalculator<ContextType> errorCalculator;

    private final @NotNull SpecularFitBase<ContextType> base;

    private SpecularFitOptimizable(
        @NotNull ShaderResources<ContextType> resources, @NotNull BasisResources<ContextType> basisResources,
        ReadonlyTextureResources<ContextType> textureResources,
        @NotNull SpecularFitResourcesWrapper<ContextType> programFactory, @NotNull TextureResolution textureResolution,
        ReadonlyNormalOptimizationSettings normalOptimizationSettings, boolean includeConstantTerm)
        throws IOException
    {
        base = new SpecularFitBase<>(basisResources.getContext(), basisResources,
            new BasisWeightResources<>(basisResources.getContext(),
                textureResolution.width, textureResolution.height, basisResources.getBasis()),
            textureResolution);

        context = resources.getContext();
        this.resources = resources;
        this.textureResolution = textureResolution;

        ShaderResources<ContextType> wrappedResources = programFactory.wrap(resources);

        // Final diffuse estimation
        diffuseOptimization = new FinalDiffuseOptimization<>(wrappedResources, textureResolution, includeConstantTerm);

        // Normal optimization module that manages its own resources
        normalOptimization = new NormalOptimization<>(
            wrappedResources,
            textureResources,
            estimationProgram -> getNormalDrawable(estimationProgram, wrappedResources),
            textureResolution, normalOptimizationSettings);

        errorCalculator = ShaderBasedErrorCalculator.create(resources.getContext(),
            () -> createErrorCalcProgram(wrappedResources),
            program -> createErrorCalcDrawable(
                // Copy textures other than error calc itself for use by error calculator.
                () -> StandardTexture.convertEnumMapToObjectMap(buildTexturesMap()), program),
            textureResolution.width, textureResolution.height);
    }

    private @NotNull Map<StandardTexture, Texture2D<ContextType>> buildTexturesMap()
    {
        Map<StandardTexture, Texture2D<ContextType>> errorCalcTextures = new EnumMap<>(base.getStandardTextures());
        errorCalcTextures.putAll(Map.of(
            StandardTexture.DIFFUSE_COLOR, diffuseOptimization.getDiffuseMap(),
            StandardTexture.NORMAL_MAP, normalOptimization.getNormalMap()));
        // Error calc intentionally excluded since we need to also pass this to the error calc drawable.
        return errorCalcTextures;
    }

    @Override
    public @NotNull ContextType getContext()
    {
        return base.getContext();
    }

    @Override
    public int getWidth()
    {
        return base.getWidth();
    }

    @Override
    public int getHeight()
    {
        return base.getHeight();
    }

    @Override
    public @NotNull Map<StandardTexture, Texture2D<ContextType>> getStandardTextures()
    {
        // Mutable copy of getSpecularTextures()
        Map<StandardTexture, Texture2D<ContextType>> standardTextures = buildTexturesMap();
        standardTextures.put(StandardTexture.ERROR, errorCalculator.getFramebufferAsTexture());
        return Collections.unmodifiableMap(standardTextures);
    }

    @Override
    public ReadonlyBasisResources<ContextType> getBasisResources()
    {
        return base.getBasisResources();
    }

    @Override
    public BasisWeightResources<ContextType> getBasisWeightResources()
    {
        return base.getBasisWeightResources();
    }

    public @NotNull RoughnessOptimization<ContextType> getRoughnessOptimization()
    {
        return base.getRoughnessOptimization();
    }

    @Override
    public @NotNull Map<TextureInfo, Texture2D<ContextType>> getTextures()
    {
        // Convert to enum-based keys to string-based keys
        Map<TextureInfo, Texture2D<ContextType>> standardTextures = StandardTexture.convertEnumMapToObjectMap(getStandardTextures());

        // make the previous result mutable and add non-standard textures
        Map<TextureInfo, Texture2D<ContextType>> textures = new HashMap<>(standardTextures);
        textures.putAll(diffuseOptimization.getNonStandardTextures());
        return Collections.unmodifiableMap(textures);
    }

    /**
     * Final diffuse estimate
     */
    public @NotNull FinalDiffuseOptimization<ContextType> getDiffuseOptimization()
    {
        return diffuseOptimization;
    }

    /**
     * Estimated surface normals
     */
    public @NotNull NormalOptimization<ContextType> getNormalOptimization()
    {
        return normalOptimization;
    }

    /**
     * Applies both basis resources and basis weight resources to the specified program if each is not null.
     * @param program
     */
    public void validateAndUseAllBasisResources(@NotNull Program<ContextType> program)
    {
        ReadonlyBasisResources<ContextType> basisResources = getBasisResources();
        if (basisResources != null)
        {
            basisResources.useWithShaderProgram(program);
        }
        else
        {
            LOG.warn("No basis resources found.");
        }

        BasisWeightResources<ContextType> basisWeightResources = getBasisWeightResources();
        if (basisWeightResources != null)
        {
            basisWeightResources.useWithShaderProgram(program);
        }
        else
        {
            LOG.warn("No basis weight resources found.");
        }
    }

    private DrawableResource<ContextType> getNormalDrawable(
        @NotNull Program<ContextType> estimationProgram, @NotNull ShaderProgramFactory<ContextType> programFactory)
    {
        DrawableResource<ContextType> drawable = resources.createDrawable(estimationProgram);
        programFactory.setupShaderProgram(estimationProgram);
        validateAndUseAllBasisResources(estimationProgram);
        return drawable;
    }

    private static <ContextType extends Context<ContextType>>
    @Nullable ProgramObject<ContextType> createErrorCalcProgram(@NotNull ShaderProgramFactory<ContextType> programFactory)
    {
        try
        {
            return programFactory.createProgram(
                new File("shaders/common/texspace_dynamic.vert"),
                new File("shaders/specularfit/errorCalc.frag"));
        }
        catch (IOException e)
        {
            LOG.error("An error occurred creating error calculation shader:", e);
            return null;
        }
    }

    private DrawableResource<ContextType> createErrorCalcDrawable(
        @NotNull ReadonlyTextureSet<ContextType> specularFit, @NotNull Program<ContextType> errorCalcProgram)
    {
        DrawableResource<ContextType> errorCalcDrawable = resources.createDrawable(errorCalcProgram);
        validateAndUseAllBasisResources(errorCalcProgram);
        
        errorCalcProgram.setTexture("tex_roughness", specularFit.getTexture(StandardTexture.ROUGHNESS));
        errorCalcProgram.setTexture("tex_normal", specularFit.getTexture(StandardTexture.NORMAL_MAP));
        errorCalcProgram.setUniform("sRGB", false);
        return errorCalcDrawable;
    }

    public static <ContextType extends Context<ContextType>> @NotNull SpecularFitOptimizable<ContextType> createNew(
        @NotNull ShaderResources<ContextType> resources, ReadonlyTextureResources<ContextType> textureResources,
        @NotNull SpecularFitResourcesWrapper<ContextType> programFactory, @NotNull MaterialBasis materialBasis,
        @NotNull TextureResolution textureResolution, ReadonlyNormalOptimizationSettings normalOptimizationSettings,
        boolean includeConstantTerm)
        throws IOException
    {
        return new SpecularFitOptimizable<>(resources,
            new SimpleBasisResources<>(resources.getContext(), materialBasis), textureResources,
            programFactory, textureResolution, normalOptimizationSettings, includeConstantTerm);
    }

    public @NotNull TextureResolution getTextureResolution()
    {
        return textureResolution;
    }

    private void optimize(@NotNull Runnable iteration, boolean multipleBasisMaterials, double convergenceTolerance, @NotNull ProgressMonitor monitor)
        throws UserCancellationException
    {
        //monitor.setMaxProgress(1.0 / convergenceTolerance);

        // Track how the error improves over iterations of the whole algorithm.
        double deltaError;
        double minDeltaError = Double.POSITIVE_INFINITY;

        do
        {
            monitor.allowUserCancellation();

            double previousIterationError = errorCalculator.getReport().getError();
            iteration.run();

            deltaError = previousIterationError - errorCalculator.getReport().getError();
            minDeltaError = Math.min(minDeltaError, deltaError);
            //monitor.setProgress(1.0 / Math.max(convergenceTolerance, minDeltaError), MessageFormat.format("Delta error: {0}", minDeltaError));
        }
        while ((multipleBasisMaterials || normalOptimization.isNormalRefinementEnabled()) &&
            // Iteration not necessary if material count is 1 and normal refinement is off.
            deltaError > convergenceTolerance);
    }

    void optimizeFromExistingBasis(
        @NotNull SpecularDecomposition specularDecomposition, @NotNull GraphicsStreamResource<ContextType> reflectanceStream,
        double convergenceTolerance, @NotNull ProgressMonitor monitor, @Nullable File debugDirectory)
        throws UserCancellationException
    {
        prepareForOptimization(reflectanceStream);
        SpecularWeightOptimization weightOptimization =
            new SpecularWeightOptimization(textureResolution, specularDecomposition.getMaterialBasis().getEnabledMaterialCount());

        optimize(
            () ->
            {
                // Use the current front normal buffer for extracting reflectance information.
                reflectanceStream.getProgram().setTexture("tex_normal", getTexture(StandardTexture.NORMAL_MAP));

                weightAndNormalIteration(specularDecomposition, reflectanceStream, weightOptimization,
                    convergenceTolerance, debugDirectory);
            },
            specularDecomposition.getMaterialBasis().getEnabledMaterialCount() > 1, convergenceTolerance, monitor);
    }

    void optimizeFromScratch(
        @NotNull ReadonlyBasisOptimizationSettings basisOptimizationSettings, @NotNull SpecularDecompositionFromScratch specularDecomposition,
        @NotNull GraphicsStreamResource<ContextType> reflectanceStream, double convergenceTolerance, @NotNull ProgressMonitor monitor,
        @Nullable File debugDirectory)
        throws UserCancellationException
    {
        prepareForOptimization(reflectanceStream);

        // Track how the error improves over iterations of the whole algorithm.
        SpecularWeightOptimization weightOptimization =
            new SpecularWeightOptimization(textureResolution, basisOptimizationSettings.getMaterialCount());

        // Instantiate once so that the memory buffers can be reused.
        GraphicsStream<ColorList[]> reflectanceStreamParallel = reflectanceStream.parallel();

        optimize(
            () ->
            {
                // Use the current front normal buffer for extracting reflectance information.
                reflectanceStream.getProgram().setTexture("tex_normal", getTexture(StandardTexture.NORMAL_MAP));

                basisOptimizationIteration(basisOptimizationSettings, specularDecomposition, reflectanceStreamParallel, monitor);
                // Graphics resources are automatically refreshed after each iteration.

                if (debugDirectory != null)
                {
                    ReadonlyBasisResources<ContextType> basisResources = getBasisResources();
                    if (basisResources != null)
                    {
                        // Save basis image visualization for reference and debugging
                        try (BasisImageCreator<ContextType> basisImageCreator =
                                 new BasisImageCreator<>(context, 2 * basisOptimizationSettings.getBasisResolution() + 1))
                        {
                            basisImageCreator.createImages(basisResources, debugDirectory);
                        }
                        catch (IOException e)
                        {
                            LOG.error("Error occurred while creating basis images:", e);
                        }
                    }
                    else
                    {
                        LOG.warn("No basis data found for which to create images.");
                    }

                    // write out diffuse texture for debugging
                    specularDecomposition.saveDiffuseMap(debugDirectory);
                }

                weightAndNormalIteration(specularDecomposition, reflectanceStream, weightOptimization,
                    convergenceTolerance, debugDirectory);
            },
            basisOptimizationSettings.getMaterialCount() > 1, convergenceTolerance, monitor);
    }

    private void weightAndNormalIteration(@NotNull SpecularDecomposition specularDecomposition, @NotNull GraphicsStream<ColorList[]> reflectanceStream,
                                          @NotNull SpecularWeightOptimization weightOptimization, double convergenceTolerance, @Nullable File debugDirectory)
    {
        if (specularDecomposition.getMaterialBasis().getEnabledMaterialCount() > 1)
        {
            weightOptimizationIteration(specularDecomposition, reflectanceStream, weightOptimization, debugDirectory);
        }

        // Prepare for error calculation and then normal optimization on the GPU.
        // Weight maps will have changed.
        // TODO: do we need to do this when basis count == 1?  Not sure where they're initialized otherwise.
        BasisWeightResources<ContextType> basisWeightResources = base.getBasisWeightResources();
        if (basisWeightResources != null)
        {
            basisWeightResources.updateFromSolution(specularDecomposition);
        }

        // Use the current front normal buffer for calculating error.
        errorCalculator.getProgram().setTexture("tex_normal", getTexture(StandardTexture.NORMAL_MAP));
        calculateError();

        if (errorCalculator.getReport().getError() > 0.0 // error == 0 probably only if there are no valid pixels
            && normalOptimization.isNormalRefinementEnabled())
        {
            normalOptimizationIteration(convergenceTolerance, debugDirectory);
        }

        // Estimate specular roughness and reflectivity.
        // This can cause error to increase but it's unclear if that poses a problem for convergence.
        base.getRoughnessOptimization().execute();

        if (debugDirectory != null)
        {
            base.getRoughnessOptimization().saveTextures(debugDirectory);

            // Log error in debug mode.
            calculateError();
        }
    }

    private void prepareForOptimization(@NotNull GraphicsStreamResource<ContextType> reflectanceStream)
    {
        // Setup reflectance extraction program
        resources.setupShaderProgram(reflectanceStream.getProgram());

        reflectanceStream.getProgram().setTexture("tex_roughness", getTexture(StandardTexture.ROUGHNESS));
    }

    private void calculateError()
    {
        LOG.debug("Calculating error...");

        // Calculate the error in preparation for normal estimation.
        errorCalculator.update();

        // Log error in debug mode.
        logError(errorCalculator.getReport());
    }

    /**
     * Also refreshes graphics resources after the iteration.
     *
     * @param basisOptimizationSettings
     * @param specularDecomposition
     * @param reflectanceStreamParallel
     * @param monitor
     */
    private void basisOptimizationIteration(
        @NotNull ReadonlyBasisOptimizationSettings basisOptimizationSettings, @NotNull SpecularDecompositionFromScratch specularDecomposition,
        @NotNull GraphicsStream<ColorList[]> reflectanceStreamParallel, @NotNull ProgressMonitor monitor)
    {
        BRDFReconstruction brdfReconstruction = new BRDFReconstruction(
            basisOptimizationSettings,
            new GeneralizedSmoothStepBasis(
                basisOptimizationSettings.getBasisResolution(),
                basisOptimizationSettings.getMetallicity(),
                basisOptimizationSettings.getSpecularMinWidth(),
                basisOptimizationSettings.getSpecularMaxWidth(),
                basisOptimizationSettings.getBasisComplexity(),
                x -> 3 * x * x - 2 * x * x * x)
//                new StepBasis(settings.microfacetDistributionResolution, settings.getMetallicity())
        );

        // Reconstruct the basis BRDFs.
        // Set up a stream and pass it to the BRDF reconstruction module to give it access to the reflectance information.
        // Operate in parallel for optimal performance.
        brdfReconstruction.execute(
            reflectanceStreamParallel.map(framebufferData -> new ReflectanceData(framebufferData[0], framebufferData[1])),
            specularDecomposition, monitor);

        // Use the current front normal buffer for calculating error.
        errorCalculator.getProgram().setTexture("tex_normal", getTexture(StandardTexture.NORMAL_MAP));

        // Prepare for error calculation on the GPU.
        // Basis functions will have changed.
        ReadonlyBasisResources<ContextType> basisResources = getBasisResources();
        if (basisResources != null)
        {
            basisResources.refreshGraphicsResources();
        }

        LOG.debug("Calculating error...");
        errorCalculator.update();
        logError(errorCalculator.getReport());
    }

    private void weightOptimizationIteration(
        @NotNull SpecularDecomposition specularDecomposition, @NotNull GraphicsStream<ColorList[]> reflectanceStream,
        @NotNull SpecularWeightOptimization weightOptimization, @Nullable File debugDirectory)
    {
        int weightBlockSize = weightOptimization.getWeightBlockSize();

        // Make sure there are enough blocks for any pixels that don't go into the weight blocks evenly.
        int blockCount = (textureResolution.width * textureResolution.height + weightBlockSize - 1) / weightBlockSize;

        // Initially assume that all texels are invalid.
        specularDecomposition.invalidateWeights();

        for (int i = 0; i < blockCount; i++) // TODO: this was done quickly; may need to be refactored
        {
            if (blockCount > 1)
            {
                LOG.info("Starting block {}...", i);
            }

            weightOptimization.execute(
                reflectanceStream.map(framebufferData -> new ReflectanceData(framebufferData[0], framebufferData[1])),
                specularDecomposition, i * weightBlockSize);

            if (debugDirectory != null)
            {
                // write out weight textures for debugging
                specularDecomposition.saveWeightMaps(debugDirectory);

                // write out diffuse texture for debugging
                specularDecomposition.saveDiffuseMap(debugDirectory);
            }
        }
    }

    private void normalOptimizationIteration(double convergenceTolerance, @Nullable File debugDirectory)
    {
        LOG.info("Optimizing normals...");

        normalOptimization.execute(normalMap ->
            {
                // Update program to use the new front buffer for error calculation.
                errorCalculator.getProgram().setTexture("tex_normal", normalMap);
                calculateError();
                return errorCalculator.getReport();
            },
            convergenceTolerance);

        if (debugDirectory != null)
        {

            saveTexture(StandardTexture.NORMAL_MAP, "PNG", debugDirectory,
                TextureResources.getTextureFilename(StandardTexture.NORMAL_MAP, "PNG"));
        }

        if (errorCalculator.getReport().getError() > errorCalculator.getReport().getPreviousError())
        {
            // Revert error calculations to the last accepted result.
            errorCalculator.reject();
        }
    }

    private static void logError(@NotNull ReadonlyErrorReport report)
    {
        LOG.debug("Error: {} (Previous error: {})", report.getError(), report.getPreviousError());
    }

    @Override
    public void close()
    {
        base.close();
        diffuseOptimization.close();
        normalOptimization.close();
        errorCalculator.close();
    }
}