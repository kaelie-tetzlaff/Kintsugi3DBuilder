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

import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.List;

public interface MaterialBasis
{
    /**
     * Returns a list of all materials.
     * Typically, the initial ordering upon load should be preserved even while enabling / disabling materials.
     * @return
     */
    Collection<? extends BasisMaterialInfo> getMaterials();

    /**
     * Returns a list of all materials (enabled or disabled) indexed by their designated location for array storage in GPU memory.
     * Enabled materials should always have indices that precede disabled materials.
     * @return
     */
    List<? extends BasisMaterialInfo> getIndexableMaterialList();

    /**
     * Finds the material with a specific internal name.
     * @param materialName
     * @return
     */
    @Nullable BasisMaterialInfo getMaterial(String materialName);

    int getMaterialCount();

    int getEnabledMaterialCount();

    int getSpecularResolution();

    void save(File outputDirectory, @Nullable String filenameOverride) throws IOException;

    default void save(File outputDirectory) throws IOException
    {
        save(outputDirectory, null);
    }

    MutableMaterialBasis copy();
}
