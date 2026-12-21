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

package kintsugi3d.builder.fit.decomposition;

import kintsugi3d.builder.core.texture.TextureResolution;
import kintsugi3d.builder.io.specular.SpecularFitSerializer;
import kintsugi3d.gl.vecmath.DoubleVector3;
import org.ejml.data.DMatrixRMaj;
import org.ejml.simple.SimpleMatrix;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public class SpecularDecompositionFromScratch extends SpecularDecompositionBase
{
    private final int materialCount;
    private final int basisResolution;

    private final DoubleVector3 @NotNull [] diffuseAlbedos;
    private final @NotNull SimpleMatrix specularRed;
    private final @NotNull SimpleMatrix specularGreen;
    private final @NotNull SimpleMatrix specularBlue;

    public SpecularDecompositionFromScratch(@NotNull TextureResolution textureResolution, int materialCount, int basisResolution)
    {
        super(textureResolution, materialCount);
        this.materialCount = materialCount;
        this.basisResolution = basisResolution;

        diffuseAlbedos = new DoubleVector3[materialCount];
        Arrays.fill(diffuseAlbedos, DoubleVector3.ZERO);

        specularRed = new SimpleMatrix(basisResolution + 1, materialCount, DMatrixRMaj.class);
        specularGreen = new SimpleMatrix(basisResolution + 1, materialCount, DMatrixRMaj.class);
        specularBlue = new SimpleMatrix(basisResolution + 1, materialCount, DMatrixRMaj.class);
    }

    @Override
    public final @NotNull MaterialBasis getMaterialBasis()
    {
        return new OptimizableMaterialBasis(this);
    }

    public final void setDiffuseAlbedo(int basisIndex, DoubleVector3 diffuseAlbedo)
    {
        diffuseAlbedos[basisIndex] = diffuseAlbedo;
    }

    public final @NotNull SimpleMatrix getSpecularRed()
    {
        return specularRed;
    }

    public final @NotNull SimpleMatrix getSpecularGreen()
    {
        return specularGreen;
    }

    public final @NotNull SimpleMatrix getSpecularBlue()
    {
        return specularBlue;
    }

    private static class OptimizableMaterialBasis implements MaterialBasis
    {
        private final SpecularDecompositionFromScratch specularDecomposition;

        OptimizableMaterialBasis(SpecularDecompositionFromScratch specularDecomposition)
        {
            this.specularDecomposition = specularDecomposition;
        }

        @Override
        public final @NotNull Collection<BasisMaterialInfo> getMaterials()
        {
            return getIndexableMaterialList();
        }

        @Override
        public final @NotNull List<BasisMaterialInfo> getIndexableMaterialList()
        {
            return IntStream.range(0, getEnabledMaterialCount())
                .mapToObj(b ->
                    new BasisMaterialInfo()
                    {
                        @Override
                        public DoubleVector3 getDiffuseColor()
                        {
                            return OptimizableMaterialBasis.this.getDiffuseColor(b);
                        }

                        @Override
                        public int getResolution()
                        {
                            return getSpecularResolution();
                        }

                        @Override
                        public double evaluateSpecularRed(int m)
                        {
                            return OptimizableMaterialBasis.this.evaluateSpecularRed(b, m);
                        }

                        @Override
                        public double evaluateSpecularGreen(int m)
                        {
                            return OptimizableMaterialBasis.this.evaluateSpecularGreen(b, m);
                        }

                        @Override
                        public double evaluateSpecularBlue(int m)
                        {
                            return OptimizableMaterialBasis.this.evaluateSpecularBlue(b, m);
                        }

                        @Override
                        public @NotNull String getName()
                        {
                            return String.format("%02d", b);
                        }

                        @Override
                        public @NotNull String getFriendlyName()
                        {
                            return String.format("Material %d", b);
                        }

                        @Override
                        public boolean isEnabled()
                        {
                            return true;
                        }

                        @Override
                        public int getGPUIndex()
                        {
                            return b;
                        }
                    })
                .collect(Collectors.toList());
        }

        @Override
        public final @Nullable BasisMaterialInfo getMaterial(@NotNull String materialName)
        {
            try
            {
                int index = Integer.parseInt(materialName);
                if (index >= 0 && index < specularDecomposition.materialCount)
                {
                    return getIndexableMaterialList().get(index);
                }
                else
                {
                    return null;
                }
            }
            catch (NumberFormatException e)
            {
                return null;
            }
        }

        @Override
        public final int getMaterialCount()
        {
            return specularDecomposition.materialCount;
        }

        @Override
        public final int getEnabledMaterialCount()
        {
            return specularDecomposition.materialCount;
        }

        @Override
        public final int getSpecularResolution()
        {
            return specularDecomposition.basisResolution;
        }

        final DoubleVector3 getDiffuseColor(int b)
        {
            return specularDecomposition.diffuseAlbedos[b];
        }

        final double evaluateSpecularRed(int b, int m)
        {
            return specularDecomposition.specularRed.get(m, b);
        }

        final double evaluateSpecularGreen(int b, int m)
        {
            return specularDecomposition.specularGreen.get(m, b);
        }

        final double evaluateSpecularBlue(int b, int m)
        {
            return specularDecomposition.specularBlue.get(m, b);
        }

        @Override
        public final void save(File outputDirectory, String filenameOverride) throws IOException
        {
            SpecularFitSerializer.serializeBasisFunctions(specularDecomposition.basisResolution, this, outputDirectory, filenameOverride);
        }

        @Override
        public final @NotNull MutableMaterialBasis copy()
        {
            List<double[]> redBasis = IntStream.range(0, specularDecomposition.materialCount)
                .mapToObj(b ->
                    IntStream.range(0, specularDecomposition.basisResolution + 1)
                        .mapToDouble(m -> evaluateSpecularRed(b, m))
                        .toArray())
                .collect(Collectors.toList());

            List<double[]> greenBasis = IntStream.range(0, specularDecomposition.materialCount)
                .mapToObj(b ->
                    IntStream.range(0, specularDecomposition.basisResolution + 1)
                        .mapToDouble(m -> evaluateSpecularGreen(b, m))
                        .toArray())
                .collect(Collectors.toList());

            List<double[]> blueBasis = IntStream.range(0, specularDecomposition.materialCount)
                .mapToObj(b ->
                    IntStream.range(0, specularDecomposition.basisResolution + 1)
                        .mapToDouble(m -> evaluateSpecularBlue(b, m))
                        .toArray())
                .collect(Collectors.toList());

            return new SimpleMaterialBasis(specularDecomposition.diffuseAlbedos, redBasis, greenBasis, blueBasis);
        }
    }
}
