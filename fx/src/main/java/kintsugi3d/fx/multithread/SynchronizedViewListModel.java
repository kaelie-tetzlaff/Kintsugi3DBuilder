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

import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.state.SelectableViewListModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class SynchronizedViewListModel implements SelectableViewListModel
{
    private final @NotNull NullableSynchronizedValue<@Nullable View> selectedCameraView;
    private final @NotNull NotNullSynchronizedValue<@NotNull List<View>> cameraViewList;
    private final @NotNull NotNullSynchronizedValue<@NotNull Boolean> cameraViewSnapEnabled;
    private final @NotNull SelectableViewListModel baseModel;

    public SynchronizedViewListModel(@NotNull SelectableViewListModel baseModel)
    {
        selectedCameraView = NullableSynchronizedValue.createFromFunctions(baseModel::getSelectedView, baseModel::setSelectedView);
        cameraViewList = NotNullSynchronizedValue.createFromFunctions(baseModel::getViewList, baseModel::setViewList);
        cameraViewSnapEnabled = NotNullSynchronizedValue.createFromFunctions(baseModel::isViewSnapEnabled, baseModel::setViewSnapEnabled);
        this.baseModel = baseModel;
    }

    /**
     * Not synchronized; may be out of sync with the view index and/or view list model.
     * @return
     */
    @Override
    public final View getSelectedView()
    {
        // Not synchronized; should be fine -- worst case scenario it's just out-of-sync with the view index and/or view list model.
        return baseModel.getSelectedView();
    }

    @Override
    public final void setSelectedView(@Nullable View cameraView)
    {
        selectedCameraView.setValue(cameraView);
    }

    @Override
    public final @NotNull List<View> getViewList()
    {
        return cameraViewList.getValue();
    }

    @Override
    public final void setViewList(@NotNull List<View> cameraViewList)
    {
        // Need to run on JavaFX thread as this will completely change the backend model for the list view.
        this.cameraViewList.setValue(cameraViewList);
    }

    @Override
    public final boolean isViewSnapEnabled()
    {
        return cameraViewSnapEnabled.getValue();
    }

    @Override
    public final void setViewSnapEnabled(boolean cameraViewSnapEnabled)
    {
        this.cameraViewSnapEnabled.setValue(cameraViewSnapEnabled);
    }
}
