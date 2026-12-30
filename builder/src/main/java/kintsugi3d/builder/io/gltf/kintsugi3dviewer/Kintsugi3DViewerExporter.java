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

package kintsugi3d.builder.io.gltf.kintsugi3dviewer;

import de.javagl.jgltf.impl.v2.TextureInfo;
import kintsugi3d.builder.core.texture.StandardTexture;
import kintsugi3d.builder.fit.decomposition.BasisResources;
import kintsugi3d.builder.io.gltf.CustomTextureExport;
import kintsugi3d.builder.io.gltf.PBRExporter;
import kintsugi3d.builder.io.gltf.StandardTextureExport;
import kintsugi3d.builder.resources.project.texture.TextureResources;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;

/**
 * Exports just what is needed for Kintsugi 3D Viewer
 */
public class Kintsugi3DViewerExporter extends PBRExporter
{
    private final Kintsugi3DViewerExtras extras = new Kintsugi3DViewerExtras();

    @StandardTextureExport(StandardTexture.DIFFUSE_COLOR)
    public final void diffuseColor(TextureInfo diffuseColor)
    {
        extras.setDiffuseTexture(diffuseColor);
    }

    @CustomTextureExport("constant")
    public final void diffuseConstant(TextureInfo diffuseConstant)
    {
        extras.setDiffuseConstantTexture(diffuseConstant);
    }

    @StandardTextureExport(StandardTexture.SPECULAR_COLOR)
    public final void specularColor(TextureInfo specularColor)
    {
        extras.setSpecularTexture(specularColor);
    }

    @StandardTextureExport(StandardTexture.ROUGHNESS)
    public void roughness(TextureInfo roughness)
    {
        // Does nothing in the glTF but flags single-channel roughness to be saved alongside the other textures.
    }

    @StandardTextureExport(StandardTexture.ERROR)
    public void error(TextureInfo error)
    {
        // Does nothing but flags that the error texture needs to be exported
    }

    @Override
    public final void finishTextures()
    {
        if (getTextureResources().getBasisResources() != null)
        {
            int materialCount = getTextureResources().getBasisResources().getActiveMaterialCount();
            if (materialCount > 0)
            {
                // Add weight images
                SpecularWeights weights = new SpecularWeights();
                weights.setStride(TextureResources.WEIGHTS_PER_CHANNEL_PACKED_IMAGE);

                for (int b = 0; b * weights.getStride() < materialCount; b++)
                {
                    String weightmapName = TextureResources.getPackedWeightMapName(b);
                    TextureInfo weightTexInfo = addTexture(weightmapName, true);
                    weights.addTexture(weightTexInfo);
                }

                extras.setSpecularWeights(weights);
            }

            extras.setBasisFunctionsUri(getBasisFunctionsUri());
        }
    }

    @Override
    public final void saveAdditionalTextures(File outputDirectory) throws IOException
    {
        // Check if we need to fallback to PNG to ensure alpha channels exist.
        String format = determineFileFormat(getTextureFileFormat(), true);
        getTextureResources().savePackedWeightMaps(format, outputDirectory, getTextureFilePrefix());

        getTextureResources().saveBasisFunctions(outputDirectory,
            String.format("%sbasisFunctions.hdr", getTextureFilePrefix()));

        // getTextureResources().saveBasisFunctions(outputDirectory,
        //     getBasisFunctionsUri());
    }

    private @NotNull String getBasisFunctionsUri()
    {
        return BasisResources.getBasisFunctionsFilename(getTextureFilePrefix());
    }

    @Override
    public final Kintsugi3DViewerExtras getExtras()
    {
        return extras;
    }
}
