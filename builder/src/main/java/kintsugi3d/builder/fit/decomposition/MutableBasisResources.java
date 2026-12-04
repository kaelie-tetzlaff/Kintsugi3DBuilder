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
import kintsugi3d.gl.core.Context;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public class MutableBasisResources<ContextType extends Context<ContextType>> extends BasisResourcesBase<ContextType>
{
    private static final Logger LOG = LoggerFactory.getLogger(MutableBasisResources.class);

    private MutableMaterialBasis basis;

    private final @Nullable BasisWeightResources<ContextType> weightResources;

    public MutableBasisResources(@NotNull ContextType context, @NotNull MutableMaterialBasis basis, @NotNull TextureResolution textureResolution)
    {
        // Load both enabled and disabled materials.  Enabled materials should always precede disabled materials.
        super(context, basis.getMaterialCount(), basis.getSpecularResolution());
        this.basis = basis;

        weightResources = new BasisWeightResources<>(context,
            textureResolution.width, textureResolution.height, basis);

        refreshGraphicsResources();
    }

    public MutableBasisResources(ContextType context, MutableMaterialBasis basis,
                                 Supplier<BasisWeightResources<ContextType>> weightResourcesFactory)
    {
        // Load both enabled and disabled materials.  Enabled materials should always precede disabled materials.
        super(context, basis.getMaterialCount(), basis.getSpecularResolution());
        this.basis = basis;

        this.weightResources = weightResourcesFactory.get();

        refreshGraphicsResources();
    }

    private MutableBasisResources(@NotNull ContextType context, @NotNull MutableMaterialBasis basis, File priorSolutionDirectory)
    {
        // Load both enabled and disabled materials.  Enabled materials should always precede disabled materials.
        super(context, basis.getMaterialCount(), basis.getSpecularResolution());
        this.basis = basis;

        BasisWeightResources<ContextType> loadedWeightResources = null;
        try
        {
            loadedWeightResources = BasisWeightResources.loadFromPriorSolution(context, priorSolutionDirectory, basis);
        }
        catch (IOException e)
        {
            LOG.error("Error loading weightmap resources from {}", priorSolutionDirectory, e);
        }
        weightResources = loadedWeightResources;

        refreshGraphicsResources();
    }

    @Override
    public final MutableMaterialBasis getBasis()
    {
        return basis;
    }

    public final @Nullable BasisWeightResources<ContextType> getWeightResources()
    {
        return weightResources;
    }

    public final void setBasis(MutableMaterialBasis basis)
    {
        this.basis = basis;
        refreshGraphicsResources();
    }

    public final @Nullable BasisMaterialInfo deleteBasisMaterial(String name)
    {
        // Delete the basis materials themselves and the corresponding weight maps
        BasisMaterialInfo deleted = basis.deleteMaterial(name);
        invalidateBasisIndexing(); // order of materials may have changed.
        return deleted;
    }

    private BasisMaterialInfo disableBasisMaterial(String name)
    {
        BasisMaterialInfo result = basis.disableMaterial(name);
        invalidateBasisIndexing(); // order of materials may have changed.
        return result;
    }

    private BasisMaterialInfo enableBasisMaterial(String name)
    {
        BasisMaterialInfo result = basis.enableMaterial(name);
        invalidateBasisIndexing(); // order of materials may have changed.
        return result;
    }

    public final BasisMaterialInfo toggleBasisMaterial(String name)
    {
        if (basis.isMaterialEnabled(name))
        {
            return disableBasisMaterial(name);
        }
        else
        {
            return enableBasisMaterial(name);
        }
    }

    public final @NotNull Map<String, BasisMaterialInfo> disableBasisMaterials(@NotNull Collection<String> materialNames)
    {
        Map<String, BasisMaterialInfo> disabled = new HashMap<>(materialNames.size());

        for (String name : materialNames)
        {
            BasisMaterialInfo material = basis.disableMaterial(name);
            disabled.put(name, material);
        }

        // order of materials may have changed.
        invalidateBasisIndexing();

        return disabled;
    }

    public final @NotNull Map<String, BasisMaterialInfo> enableBasisMaterials(@NotNull Collection<String> materialNames)
    {
        Map<String, BasisMaterialInfo> enabled = new HashMap<>(materialNames.size());

        for (String name : materialNames)
        {
            BasisMaterialInfo material = basis.enableMaterial(name);
            enabled.put(name, material);
        }

        // order of materials may have changed.
        invalidateBasisIndexing();

        return enabled;
    }

    private void invalidateBasisIndexing()
    {
        refreshGraphicsResources();

        if (weightResources != null)
        {
            weightResources.refreshWeightMapOrdering();
        }
    }

    /**
     * Loads basis functions from a prior solution.
     * Does not load diffuse basis colors, so a diffuse map should instead be optimized to cover diffuse.
     * @param priorSolutionDirectory The directory from which to load a prior solution.
     * @throws IOException If a part of the solution cannot be loaded form file.
     */
    public static <ContextType extends Context<ContextType>> @Nullable MutableBasisResources<ContextType> loadFromPriorSolution(
        @NotNull ContextType context, File priorSolutionDirectory)
    {
        try
        {
            MutableMaterialBasis basis =
                SpecularFitSerializer.deserializeBasisFunctions(priorSolutionDirectory);

            if (basis != null)
            {
                return new MutableBasisResources<>(context, basis, priorSolutionDirectory);
            }
            else
            {
                return null;
            }
        }
        catch (IOException e)
        {
            LOG.error("Error loading basis functions from {}", priorSolutionDirectory, e);
            return null;
        }
    }
}
