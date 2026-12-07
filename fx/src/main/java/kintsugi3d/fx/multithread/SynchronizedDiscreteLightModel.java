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

import kintsugi3d.builder.state.scene.DiscreteLightModel;
import kintsugi3d.builder.state.scene.DiscreteLightModelBase;
import kintsugi3d.gl.vecmath.Vector3;
import org.jetbrains.annotations.NotNull;

public class SynchronizedDiscreteLightModel extends DiscreteLightModelBase
{
    private final @NotNull DiscreteLightModel baseModel;
    private final @NotNull NotNullSynchronizedValue<@NotNull Vector3> color;
    private final @NotNull NotNullSynchronizedValue<@NotNull Float> spotSize;
    private final @NotNull NotNullSynchronizedValue<@NotNull Float> spotTaper;

    public SynchronizedDiscreteLightModel(@NotNull DiscreteLightModel baseModel)
    {
        super(new SynchronizedViewpointModel(baseModel));
        this.baseModel = baseModel;

        color = NotNullSynchronizedValue.createFromFunctions(baseModel::getColor, baseModel::setColor);
        spotSize = NotNullSynchronizedValue.createFromFunctions(baseModel::getSpotSize, baseModel::setSpotSize);
        spotTaper = NotNullSynchronizedValue.createFromFunctions(baseModel::getSpotTaper, baseModel::setSpotTaper);
    }

    @Override
    public final boolean isEnabled()
    {
        return baseModel.isEnabled();
    }

    @Override
    public final @NotNull Vector3 getColor()
    {
        return color.getValue();
    }

    @Override
    public final float getSpotSize()
    {
        return spotSize.getValue();
    }

    @Override
    public final float getSpotTaper()
    {
        return spotTaper.getValue();
    }

    @Override
    public final void setColor(@NotNull Vector3 color)
    {
        this.color.setValue(color);
    }

    @Override
    public final void setSpotSize(float spotSize)
    {
        this.spotSize.setValue(spotSize);
    }

    @Override
    public final void setSpotTaper(float spotTaper)
    {
        this.spotTaper.setValue(spotTaper);
    }
}
