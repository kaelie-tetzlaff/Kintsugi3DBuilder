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

import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.fx.controllers.paged.FileChooserSelection;
import kintsugi3d.fx.controllers.paged.NonDataSelectionPageController;
import kintsugi3d.fx.controllers.paged.Selection;
import kintsugi3d.fx.internal.ObservableProjectModel;
import kintsugi3d.fx.util.StaticUtilities;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.AbstractMap.SimpleEntry;
import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class EyedropperImageSelectionController extends NonDataSelectionPageController
{
    private static final Logger LOG = LoggerFactory.getLogger(EyedropperImageSelectionController.class);

    private final Selection primaryViewSelection = new Selection()
    {
        @Override
        public @Nullable String getDetails()
        {
            View view = Global.io().getLoadedViewSet().getPrimaryView();
            if (view != null)
            {
                return String.format("Selected: %s", view.getImageFile().getName());
            }
            else
            {
                return null;
            }
        }

        @Override
        public boolean trySelect()
        {
            getPage().setNextPageEnabled(true);
            return true;
        }

        @Override
        public boolean tryAdvanceAsSelection()
        {
            View view = Global.io().getLoadedViewSet().getPrimaryView();
            if (view != null)
            {
                try
                {
                    // Just validate that the full res image file exists.
                    File imageFile = view.findFullResImageFile();

                    // Remember the image even if it was just the calibrated primary view.
                    // We need to be able to tell if the primary view changes.
                    // (If it does, users will be given the option to use the old primary view as ("previous view")
                    // We will handle elsewhere the requirement that the primary view be recognized as the previous view
                    // and select that option rather than previous view when applicable.
                    return tryAdvanceForFile(imageFile);
                }
                catch (FileNotFoundException e)
                {
                    error("File not found", String.format("Could not find file: %s", view.getFullResImageFile()));
                    return false;
                }
            }
            else
            {
                error("No primary view selected", "No primary view selected.");
                return false;
            }
        }
    };

    /**
     * Lazily loaded in getChoices to allow it to safely capture the controller.
     */
    private FileChooserSelection selectImageFile;

    private final Selection previousImageSelection = new Selection()
    {
        // Remember what the previous file was before initiating the current flow.
        // We don't want this to change to a new selection if the user goes back to this page after advancing.
        private @Nullable File previousFile;

        private File getPreviousFile()
        {
            // Lazy initialization.
            // If the previous file was ACTUALLY null, then we shouldn't be using this selection object at all
            // (we should be using the no-op "Skip" selection instead)
            if (previousFile == null)
            {
                previousFile = getState().getProjectModel().getColorCheckerFile();
            }

            return previousFile;
        }

        @Override
        public void onRefresh()
        {
            // Initialize on refresh if it hasn't been initialized already.
            // (We aren't initializing this in initPage, meaning that we are assuming that
            // previous pages won't mess with the color checker file selection
            getPreviousFile();
        }

        @Override
        public @NotNull String getDetails()
        {
            return String.format("Selected: %s",
                Objects.requireNonNull(getPreviousFile(), "Previous image selection has not been initialized").getName());
        }

        @Override
        public boolean trySelect()
        {
            getPage().setNextPageEnabled(true);
            return true;
        }

        @Override
        public boolean tryAdvanceAsSelection()
        {
            return tryAdvanceForFile(getPreviousFile());
        }
    };

    private final Selection skip = new Selection()
    {
        @Override
        public boolean trySelect()
        {
            getPage().setNextPageEnabled(false);
            return true;
        }

        @Override
        public boolean tryAdvanceAsSelection()
        {
            // Clear any previously selected color checker file and associated tone calibration.
            if (tryAdvanceForFile(null))
            {
                CountDownLatch latch = new CountDownLatch(1);

                // Since we're skipping the whole eyedropper page, we need to calibrate light intensity here instead so that the option has an effect.
                Global.io().recalibrateLightIntensity(latch::countDown);

                // Intentionally wait until recalibration completes:
                // should not take long and this version wants to block the UI thread to avoid race conditions.
                try
                {
                    LOG.info("Awaiting light intensity calibration.");
                    latch.await(5L, TimeUnit.SECONDS); // max 5 second timeout.
                    LOG.info("Light intensity calibration complete.");

                    return true;
                }
                catch (InterruptedException e)
                {
                    String message = "Light intensity recalibration interrupted.  The project state may no longer be consistent.  Please try again.";
                    LOG.error(message, e);
                    error("Operation interrupted", message);
                    return false;
                }
            }
            else
            {
                return false;
            }
        }
    };

    @Override
    protected final Selection getInitialSelection()
    {
        if (hasPreviousColorCheckerImage())
        {
            return previousImageSelection;
        }
        else
        {
            return primaryViewSelection;
        }
    }

    @Override
    protected final void onInitPage()
    {
        // Gets the original primary view from when the window was opened.
        // (i.e. the primary view corresponding to the last time the eyedropper task was performed, if any --
        // if using primary view as the actual image for the eyedropper task,
        // we need to reset the tone calibration if the current primary view is not the same as this.)
        @Nullable View previousPrimaryView = Global.io().getLoadedViewSet().getPrimaryView();

        if (selectImageFile == null)
        {
            selectImageFile = new FileChooserSelection(this, this::tryAdvanceForFile, this::getInitialDirectory);
            selectImageFile.getFileChooser().setTitle("Select tone calibration image");
        }
    }

    @Override
    protected final boolean canBeConfirmation()
    {
        return true;
    }

    @Override
    protected final @NotNull String getPrompt()
    {
        return "What image do you want to use for tone calibration?";
    }

    @Override
    protected final @NotNull List<Entry<String, Selection>> getChoices()
    {
        List<Entry<String, Selection>> choices = new ArrayList<>(3);
        choices.add(new SimpleEntry<>("Use calibrated reference view", primaryViewSelection));
        choices.add(new SimpleEntry<>("Select image from file...", selectImageFile));

        if (hasPreviousColorCheckerImage())
        {
            choices.add(new SimpleEntry<>("Use previously chosen image", previousImageSelection));
        }
        else
        {
            choices.add(new SimpleEntry<>("Skip (no tone curve)", skip));
        }
        return Collections.unmodifiableList(choices);
    }

    private boolean hasPreviousColorCheckerImage()
    {
        ObservableProjectModel project = getState().getProjectModel();
        File colorCheckerFile = project.getColorCheckerFile();
        if (colorCheckerFile != null && colorCheckerFile.exists())
        {
            View view = Global.io().getLoadedViewSet().getPrimaryView();
            return view == null || !Objects.equals(colorCheckerFile, view.tryFindFullResImageFile());
        }
        else
        {
            return false;
        }
    }

    private boolean tryAdvanceForFile(@Nullable File imageFile)
    {
        ViewSet viewSet = Global.io().getLoadedViewSet();
        View primaryView = viewSet.getPrimaryView();

        ObservableProjectModel projectModel = getState().getProjectModel();
        File oldImageFile = projectModel.getColorCheckerFile();

        if (oldImageFile == null && viewSet.hasCustomLuminanceEncoding() && primaryView != null)
        {
            // Cover the case for older projects where eyedropper image was not recorded if it was the primary view.
            oldImageFile = primaryView.tryFindFullResImageFile();
        }

        // For tone calibration to remain valid, we need to be referencing the same image file.
        if (Objects.equals(imageFile, oldImageFile))
        {
            // Luminance encoding did not need to be cleared.

            // Might be non-null if the old image file was null
            setColorCheckerImage(imageFile);

            return true;
        }
        else //noinspection VariableNotUsedInsideIf
            if (confirmAndClearLuminanceEncoding(imageFile == null ?
            "Clear tone calibration image?" :
            "Change tone calibration image?")) // Change to the image file; need to confirm luminance encoding reset.
        {
            // Luminance encoding was cleared.

            setColorCheckerImage(imageFile);

            return true;
        }
        else
        {
            // User canceled after warning.
            return false;
        }
    }

    private void setColorCheckerImage(@Nullable File imageFile)
    {
        if (imageFile != null)
        {
            LOG.debug("Setting new color calibration image: {}", imageFile);
        }
        else
        {
            LOG.debug("No explicit color calibration image set.");
        }

        getState().getProjectModel().setColorCheckerFile(imageFile);

        //noinspection VariableNotUsedInsideIf
        if (imageFile != null) // Make sure the user didn't select "Skip"
        {
            // Now create a default luminance encoding.
            ensureLuminanceEncodingExists();
        }
    }

    /**
     *
     * @return true if user cancelled; false otherwise (luminance encoding is cleared).
     */
    private static boolean confirmAndClearLuminanceEncoding(String message)
    {
        ViewSet viewSet = Global.io().getLoadedViewSet();
        if (viewSet.hasCustomLuminanceEncoding())
        {
            Dialog<ButtonType> alert = StaticUtilities.createConfirmDialog("This will clear any previous tone calibration values!");

            alert.setHeaderText(message);


            Optional<@NotNull ButtonType> confirmResult = alert.showAndWait();
            if (confirmResult.isEmpty() || !Objects.equals(confirmResult.get(), ButtonType.OK))
            {
                return false;
            }
        }

        viewSet.clearLuminanceEncoding();
        return true;
    }

    private static void ensureLuminanceEncodingExists()
    {
        ViewSet viewSet = Global.io().getLoadedViewSet();
        if (!viewSet.hasCustomLuminanceEncoding())
        {
            // Skip was not selected and view set doesn't currently have a luminance encoding:
            // Give it a "dummy" encoding so that the checkbox is selected by default on the next page.
            viewSet.setLuminanceEncoding(new double[]{1.0}, new byte[]{(byte) 0xFF});
        }
    }

    private File getInitialDirectory()
    {
        File colorCheckerFile = getState().getProjectModel().getColorCheckerFile();
        if (colorCheckerFile != null && colorCheckerFile.exists())
        {
            return colorCheckerFile.getParentFile();
        }
        else
        {
            ViewSet viewSet = Global.io().getLoadedViewSet();
            return viewSet.getFullResImageDirectory();
        }
    }
}
