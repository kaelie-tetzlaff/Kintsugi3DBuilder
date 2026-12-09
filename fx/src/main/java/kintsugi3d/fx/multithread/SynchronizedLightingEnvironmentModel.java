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

package kintsugi3d.fx.multithread;

import kintsugi3d.builder.state.scene.LightingEnvironmentModelBase;
import kintsugi3d.builder.state.scene.ManipulableLightingEnvironmentModel;
import kintsugi3d.fx.controllers.scene.lights.ObservableLightGroupSettings;
import org.jetbrains.annotations.NotNull;

public class SynchronizedLightingEnvironmentModel extends LightingEnvironmentModelBase<SynchronizedDiscreteLightModel>
{
    private final @NotNull ManipulableLightingEnvironmentModel baseModel;
    private final @NotNull NotNullSynchronizedValue<@NotNull Integer> selectedLightIndex;

    public SynchronizedLightingEnvironmentModel(@NotNull ManipulableLightingEnvironmentModel baseModel)
    {
        super(ObservableLightGroupSettings.LIGHT_LIMIT,
            index -> new SynchronizedDiscreteLightModel(baseModel.getLight(index)),
            new SynchronizedEnvironmentModel(baseModel.getEnvironmentModel()));
        this.baseModel = baseModel;
        selectedLightIndex = NotNullSynchronizedValue.createFromFunctions(baseModel::getSelectedLightIndex, baseModel::setSelectedLightIndex);
    }

    @Override
    public final int getLightCount()
    {
        return baseModel.getLightCount();
    }

    @Override
    public final int getMaxLightCount()
    {
        return baseModel.getMaxLightCount();
    }

    @Override
    public final boolean isLightWidgetEnabled(int index)
    {
        return baseModel.isLightWidgetEnabled(index);
    }

    @Override
    public final int getSelectedLightIndex()
    {
        return selectedLightIndex.getValue();
    }

    @Override
    public final void setSelectedLightIndex(int index)
    {
        selectedLightIndex.setValue(index);
    }
}
