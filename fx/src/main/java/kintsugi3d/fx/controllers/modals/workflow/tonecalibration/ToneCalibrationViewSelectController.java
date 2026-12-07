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

package kintsugi3d.fx.controllers.modals.workflow.tonecalibration;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanExpression;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.fx.controllers.modals.viewselect.ViewSelectController;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ToneCalibrationViewSelectController extends ViewSelectController
{
    private static final Logger LOG = LoggerFactory.getLogger(ToneCalibrationViewSelectController.class);

    @SuppressWarnings("FieldCanBeLocal")
    private BooleanExpression selectedViewValidity;

    @Override
    public final void onInit()
    {
        selectedViewValidity = Bindings.createBooleanBinding(
            () -> Global.io().getLoadedViewSet().findViewByName(getSelectedViewName()) != null,
            selectedViewNameProperty());

        getCanAdvanceObservable().bind(selectedViewNameProperty().isNotNull().and(selectedViewValidity));
    }

    @Override
    public final boolean tryConfirm()
    {
        return false;
    }

    @Override
    public final boolean tryAdvance()
    {
        ViewSet viewSet = Global.io().getLoadedViewSet();

        View view = viewSet.findViewByName(getSelectedViewName());
        if (view != null)
        {
            // We don't need to worry about clearing tone calibration curve here --
            // if the actual image used for eyedropper doesn't change (i.e. if it's a manually selected file)
            // then we don't need to clear the curve (and in fact there might be a use case for tweaking the view
            // used for intensity calibration without re-doing the eyedropper task).
            // The reset should happen when advancing from the image selection page to the eyedropper page.
            // Also, that way there isn't a behavior discrepancy between the image selection page (with no cancel behavior)
            // and the eyedropper page (which cancels and reverts to the tone calibration from when the window was opened).
            // No matter which page we cancel from, the post-condition should be that the tone calibration is what it was
            // when the window was first opened.  By only changing tone calibration when transitioning to the last page,
            // we can ensure that this post-condition is satisfied.
            viewSet.setPrimaryView(view);
            return true;
        }
        else
        {
            warning("Cannot advance", "No primary view selected.");
            return false;
        }
    }

    @Override
    protected final @NotNull String getHintText()
    {
        return "Select tone calibration view";
    }

    @Override
    protected final boolean canRotateView()
    {
        return false;
    }

    @Override
    protected final boolean canSelectNullView()
    {
        return false;
    }
}
