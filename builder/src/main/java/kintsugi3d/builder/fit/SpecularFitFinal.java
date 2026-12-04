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
import kintsugi3d.builder.fit.decomposition.BasisWeightResources;
import kintsugi3d.builder.fit.decomposition.MutableBasisResources;
import kintsugi3d.builder.fit.decomposition.MutableMaterialBasis;
import kintsugi3d.builder.fit.finalize.AlbedoORMOptimization;
import kintsugi3d.builder.fit.finalize.FinalDiffuseOptimization;
import kintsugi3d.builder.resources.project.texture.ReadonlyTextureResources;
import kintsugi3d.builder.resources.project.texture.TextureResourcesBase;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.core.ReadonlyTexture2D;
import kintsugi3d.gl.core.Texture2D;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Can do the roughness / ORM map fit, hole fill, etc., but should not need access to the original photographs
 *
 * @param <ContextType>
 */
public final class SpecularFitFinal<ContextType extends Context<ContextType>>
    extends TextureResourcesBase<ContextType>
{
    private final @NotNull Map<TextureInfo, Texture2D<ContextType>> managedTextures;
    private final @Nullable AlbedoORMOptimization<ContextType> albedoORMOptimization;

    private final @Nullable MutableBasisResources<ContextType> mutableBasisResources;

    private final @NotNull SpecularFitBase<ContextType> base;

    public static <ContextType extends Context<ContextType>> @NotNull SpecularFitFinal<ContextType> createEmpty(
        @NotNull ReadonlyTextureResources<ContextType> original, @NotNull MutableMaterialBasis basis, @NotNull TextureResolution textureResolution) throws IOException
    {
        return new SpecularFitFinal<>(original, basis, textureResolution);
    }

    private SpecularFitFinal(@NotNull ReadonlyTextureResources<ContextType> original,
                             @NotNull MutableBasisResources<ContextType> basisResources, @NotNull TextureResolution textureResolution)
        throws IOException
    {
        base = new SpecularFitBase<>(
            basisResources.getContext(), basisResources, basisResources.getWeightResources(), textureResolution);
        mutableBasisResources = basisResources;

        ContextType context = original.getContext();

        managedTextures = new HashMap<>(original.getTextures().size());

        // Copy all texture names not handled elsewhere
        managedTextures.putAll(original.getTextures().entrySet().stream()
            .filter(entry ->
                // Skip specular color and roughness maps that are handled by SpecularFitBase:
                !StandardTexture.SPECULAR_COLOR.getDetails().equals(entry.getKey()) && !StandardTexture.ROUGHNESS.getDetails().equals(entry.getKey()))
            .collect(Collectors.toMap(Entry::getKey,
                entry -> context.getTextureFactory()
                    .build2DColorTexture(textureResolution.width, textureResolution.height)
                    .setInternalFormat(Objects.requireNonNull(entry.getValue().getInternalUncompressedColorFormat(),
                        "Compressed texture formats are not supported for specular fit.")) // copy format of the original.
                    .setLinearFilteringEnabled(true)
                    .createTexture())));

        // Copy actual occlusion map as a bit of a special case since it's not handled by optimization.
        ReadonlyTexture2D<ContextType> occlusionMap = original.getTexture(StandardTexture.OCCLUSION);
        albedoORMOptimization = occlusionMap == null ?
            AlbedoORMOptimization.createWithoutOcclusion(context, textureResolution) :
            AlbedoORMOptimization.createWithOcclusion(occlusionMap.copy(), textureResolution);
    }

    private SpecularFitFinal(@NotNull ReadonlyTextureResources<ContextType> original, @NotNull MutableMaterialBasis basis, @NotNull TextureResolution textureResolution)
        throws IOException
    {
        this(original, new MutableBasisResources<>(original.getContext(), basis, textureResolution), textureResolution);
    }

    private SpecularFitFinal(
        @NotNull ContextType context, @Nullable MutableBasisResources<ContextType> basisResources, File priorSolutionDirectory)
        throws IOException
    {
        base = new SpecularFitBase<>(context, basisResources,
            basisResources != null ? basisResources.getWeightResources() : null, priorSolutionDirectory);

        mutableBasisResources = basisResources;

        managedTextures = new HashMap<>(StandardTexture.values().length);

        addStandardTexture(StandardTexture.DIFFUSE_COLOR, priorSolutionDirectory);
        addStandardTexture(StandardTexture.NORMAL_MAP, priorSolutionDirectory);
        addStandardTexture(StandardTexture.ERROR, priorSolutionDirectory);

        // TODO store a list of non-standard textures in the project file rather than hard-coding here.
        addTexture(FinalDiffuseOptimization.CONSTANT_TRANSLUCENCY_MAP, priorSolutionDirectory);

        try
        {
            albedoORMOptimization = AlbedoORMOptimization.loadFromPriorSolution(context, priorSolutionDirectory);
        }
        catch (IOException e)
        {
            throw new IOException("Error loading albedo / ORM maps", e);
        }
    }

    private SpecularFitFinal(@NotNull ContextType context, File priorSolutionDirectory) throws IOException
    {
        this(context, MutableBasisResources.loadFromPriorSolution(context, priorSolutionDirectory), priorSolutionDirectory);
    }

    public static <ContextType extends Context<ContextType>> @NotNull SpecularFitFinal<ContextType> loadFromPriorSolution(
        @NotNull ContextType context, File priorSolutionDirectory) throws IOException
    {
        return new SpecularFitFinal<>(context, priorSolutionDirectory);
    }

    private void addStandardTexture(@NotNull StandardTexture standardTex, File priorSolutionDirectory) throws IOException
    {
        // Load texture file
        Texture2D<ContextType> texture = loadTexture(standardTex.getDetails().name, priorSolutionDirectory);

        if (texture != null)
        {
            managedTextures.put(standardTex.getDetails(), texture);
        }
    }

    private void addTexture(@NotNull TextureInfo textureInfo, File priorSolutionDirectory) throws IOException
    {
        // Load texture file
        Texture2D<ContextType> texture = loadTexture(textureInfo.name, priorSolutionDirectory);

        if (texture != null)
        {
            managedTextures.put(textureInfo, texture);
        }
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
    public @NotNull ContextType getContext()
    {
        return base.getContext();
    }

    @Override
    public @NotNull Map<TextureInfo, Texture2D<ContextType>> getTextures()
    {
        Map<TextureInfo, Texture2D<ContextType>> mergedMaps =
            new HashMap<>(base.getSpecularTextureCount() + managedTextures.size()
                + (albedoORMOptimization == null ? 0 : albedoORMOptimization.getTextureCount()));

        mergedMaps.putAll(base.getTextures());
        mergedMaps.putAll(managedTextures);

        if (albedoORMOptimization != null)
        {
            mergedMaps.putAll(albedoORMOptimization.getTextures());
        }

        return Collections.unmodifiableMap(mergedMaps);
    }

    @Override
    protected @Nullable MutableBasisResources<ContextType> getMutableBasisResources()
    {
        return mutableBasisResources;
    }

    @Override
    public BasisWeightResources<ContextType> getMutableBasisWeightResources()
    {
        return base.getBasisWeightResources();
    }

    public @Nullable AlbedoORMOptimization<ContextType> getAlbedoORMOptimization()
    {
        return albedoORMOptimization;
    }

    @Override
    public void close()
    {
        base.close();

        for (Texture2D<ContextType> texture : managedTextures.values())
        {
            texture.close();
        }
        managedTextures.clear();

        if (albedoORMOptimization != null)
        {
            albedoORMOptimization.close();
        }
    }
}
