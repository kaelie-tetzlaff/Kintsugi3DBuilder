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

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import javafx.stage.Stage;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.SampledLuminanceEncoding;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.io.RecentProjects;
import kintsugi3d.builder.rendering.Rendering;
import kintsugi3d.fx.controllers.modals.LiveProjectSettingsManager;
import kintsugi3d.fx.controllers.paged.NonDataPageControllerBase;
import kintsugi3d.fx.controllers.sidebar.ImageDetailsController;
import kintsugi3d.fx.util.ZoomSafeImageView;
import kintsugi3d.gl.vecmath.Vector3;
import kintsugi3d.util.SRGB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.DoubleUnaryOperator;
import java.util.stream.IntStream;

public class EyedropperController extends NonDataPageControllerBase
{
    private static final Logger LOG = LoggerFactory.getLogger(EyedropperController.class);

    private static final String[] VALID_EXTENSIONS = {"*.jpg", "*.jpeg", "*.png", "*.gif", "*.tif", "*.tiff", "*.png", "*.bmp", "*.wbmp"};

    private static final double[] LINEAR_LUMINANCE_VALUES = { 0.031, 0.090, 0.198, 0.362, 0.591, 0.900 };

    @FXML private VBox eyedropperImageRoot;
    @FXML private VBox outerVbox;

    @FXML private GridPane curveValuesRoot;

    @FXML private Pane selectionPane;

    @FXML private Rectangle selectionRectangle;
    @FXML private Rectangle finalSelectRect1;
    @FXML private Rectangle finalSelectRect2;
    @FXML private Rectangle finalSelectRect3;
    @FXML private Rectangle finalSelectRect4;
    @FXML private Rectangle finalSelectRect5;
    @FXML private Rectangle finalSelectRect6;

    @FXML private CheckBox useCurveCheckbox;
    @FXML private CheckBox distanceCompensationCheckbox; // inverse-square attenuation
    @FXML private CheckBox flatfieldCheckbox;

    @FXML private Button chooseImageButton; // appears on top of the image view pane --> visible upon opening
    @FXML private Button chooseNewImageButton; //appears below the color selection txt fields --> hidden upon opening
    @FXML private Button button1, button2, button3, button4, button5, button6;

    @FXML private TextField txtField1, txtField2, txtField3, txtField4, txtField5, txtField6;

    @FXML private Label colorLabel;

    @FXML private ImageDetailsController imageDetailsController;

    private @Nullable Button sourceButton;

    private List<Rectangle> finalSelectRectangles;

    private List<Color> selectedColors;

    static final String DEFAULT_BUTTON_TEXT = "Select Tone Patch";

    private boolean isSelecting; // enabled by "Select Tone Patch" buttons and disabled when selection is finished

    private final ObjectProperty<Image> selectedFile = new SimpleObjectProperty<>(null);
    private final BooleanProperty infiniteLightSources = new SimpleBooleanProperty(); // opposite of distance compensation

    // For flatfield setting
    private final LiveProjectSettingsManager projectSettingsManager = new LiveProjectSettingsManager();

    // Use short to avoid sign issues
    private double @Nullable [] prevLinearLuminanceValues;
    private byte @Nullable [] prevEncodedLuminanceValues;

    private @Nullable File prevColorCheckerImageFile;
    private Vector3[] prevLightIntensities;

    private final AtomicBoolean lightIntensitiesPending = new AtomicBoolean();

    private double anchorX;
    private double anchorY;

    /**
     * Set to true after the first time the warning about using multiple images for tone calibration has been shown
     * to prevent the warning from appearing every time.
     */
    private boolean showMultiImageWarning = true;

    private final Map<Button, TextField> textFieldForButton = new HashMap<>(6);
    private final Map<Button, Rectangle> rectangleForButton = new HashMap<>(6);
    private final Map<Rectangle, TextField> textFieldForRectangle = new HashMap<>(6);
    private final Map<TextField, Rectangle> rectangleForTextField = new HashMap<>(6);

    @Override
    public final Region getRootNode()
    {
        return outerVbox;
    }

    @Override
    public final void initPage()
    {
        //Image settings/looks
        imageDetailsController.getDisplayImage().setPreserveRatio(true);
        imageDetailsController.getDisplayImage().setSmooth(true);

        isSelecting = false;
        selectionPane.setMouseTransparent(true); //Prevent pane from absorbing clicks

        selectedColors = new ArrayList<>(6);

        finalSelectRectangles = new ArrayList<>(6);
        finalSelectRectangles.add(finalSelectRect1);
        finalSelectRectangles.add(finalSelectRect2);
        finalSelectRectangles.add(finalSelectRect3);
        finalSelectRectangles.add(finalSelectRect4);
        finalSelectRectangles.add(finalSelectRect5);
        finalSelectRectangles.add(finalSelectRect6);

        registerToneWidget(button1, txtField1, finalSelectRect1);
        registerToneWidget(button2, txtField2, finalSelectRect2);
        registerToneWidget(button3, txtField3, finalSelectRect3);
        registerToneWidget(button4, txtField4, finalSelectRect4);
        registerToneWidget(button5, txtField5, finalSelectRect5);
        registerToneWidget(button6, txtField6, finalSelectRect6);

        button1.disableProperty().bind(selectedFile.isNull());
        button2.disableProperty().bind(selectedFile.isNull());
        button3.disableProperty().bind(selectedFile.isNull());
        button4.disableProperty().bind(selectedFile.isNull());
        button5.disableProperty().bind(selectedFile.isNull());
        button6.disableProperty().bind(selectedFile.isNull());

        eyedropperImageRoot.disableProperty().bind(useCurveCheckbox.selectedProperty().not());
        curveValuesRoot.disableProperty().bind(useCurveCheckbox.selectedProperty().not());
        flatfieldCheckbox.disableProperty().bind(distanceCompensationCheckbox.selectedProperty().not());

        useCurveCheckbox.selectedProperty().addListener(obs -> tryApply());
        distanceCompensationCheckbox.selectedProperty().addListener(obs -> tryApply());

        projectSettingsManager.bindBooleanSetting(flatfieldCheckbox, "flatfieldCorrected");

        // Set up inverse relationship
        infiniteLightSources.addListener((obs, oldVal, newVal) ->
            distanceCompensationCheckbox.setSelected(!newVal));
        distanceCompensationCheckbox.selectedProperty().addListener((obs, oldVal, newVal) ->
            infiniteLightSources.set(!newVal));
        projectSettingsManager.bindBooleanSetting(infiniteLightSources, "infiniteLightSources");
        distanceCompensationCheckbox.setSelected(!infiniteLightSources.get());

        setCanAdvance(true);
        setCanConfirm(true);

        // Set previous values when the window first opens so that we can revert everything back if the user cancels.
        // (The only thing that might not be reverted would be the primary view selection from an earlier page --
        // that is expected to persist, but the light intensities derived from it should only persist if the flow is fully completed.)
        // Because this is initialized when the window opens, that means that there is an implicit assumption that
        // any changes to these values on prior pages should also be reverted by this page.
        // This is a unique requirement for this feature because we want to keep these three properties in sync
        // so that if one is reverted they all are reverted -- and for any to persist, the user flow must run to completion.
        // At the time of writing, the only place that these values should be getting changed is either on this page directly,
        // or from the immediately previous page as part of the action of navigating to this page.
        // If at a later point in time the values get changed earlier in the flow, then earlier pages would also have
        // to roll these back to maintain consistency.

        // Color checker image file selection if not the primary view.
        prevColorCheckerImageFile = getState().getProjectModel().getColorCheckerFile();

        // View intensities derived from primary view.
        ViewSet viewSet = Global.io().getLoadedViewSet();

        synchronized (lightIntensitiesPending)
        {
            prevLightIntensities = IntStream.range(0, viewSet.getLightCount()).mapToObj(viewSet::getLightIntensity).toArray(Vector3[]::new);
        }

        // Luminance encoding set on this page.
        if (viewSet.hasCustomLuminanceEncoding())
        {
            prevLinearLuminanceValues = viewSet.getLinearLuminanceValues();
            prevEncodedLuminanceValues = viewSet.getEncodedLuminanceValues();

            // Check if encoding is not "trivial"
            // (The previous page will use a trivial encoding to force the tone curve checkbox to be enabled by default
            // but that should not be retained when cancelling)
            // If somehow a trivial encoding was previously stored, this could be considered a bit of "housekeeping"
            // as that encoding has no effect and could have a small impact on memory usage / performance

            assert prevEncodedLuminanceValues != null;
            assert prevLinearLuminanceValues != null;

            //noinspection FloatingPointEquality
            if (prevEncodedLuminanceValues.length == 1 && prevLinearLuminanceValues[0] == 1.0 && (0x00FF & prevEncodedLuminanceValues[0]) == 255)
            {
                // If the user cancels, this indicates that we should clear the luminance encoding on the view set
                prevEncodedLuminanceValues = null;
            }
        }
    }

    @Override
    public final void refresh()
    {
        ViewSet viewSet = Global.io().getLoadedViewSet();

        // Refresh the text fields and retrieve their new values.
        // This should happen every time this page loads (so if another page changes the luminance encoding, we'll see it here).
        // Do this first since other updates can break if the text fields aren't valid.
        refreshToneValueTextFields(viewSet.getLuminanceEncoding().getEncodeFunction());

        // Initialize from loaded view set (projectSettingsManager will handle flatfieldCorrected)
        useCurveCheckbox.setSelected(viewSet.hasCustomLuminanceEncoding());

        // Refresh the visual squares in the UI.
        for (Rectangle rect : finalSelectRectangles)
        {
            rect.setVisible(true);
            updateFinalSelectRect(rect);
        }

        projectSettingsManager.refresh(); // for flatfield setting

        // Set color checker image
        setImage(getColorCheckerFile());

        // Make sure the internal view set and the rendered 3D viewport reflects the data in the UI.
        tryApply();
    }

    private @Nullable File getColorCheckerFile()
    {
        File colorCheckerFile = getState().getProjectModel().getColorCheckerFile();

        if (colorCheckerFile != null)
        {
            return colorCheckerFile;
        }
        else
        {
            View primaryView = Global.io().getLoadedViewSet().getPrimaryView();
            return primaryView == null ? null : primaryView.tryFindFullResImageFile();
        }
    }

    @Override
    public final boolean tryConfirm()
    {
        String confirmationFailed = "Confirmation failed";
        try
        {
            // light intensities depend on whether inverse-square attenuation is enabled
            CountDownLatch latch = new CountDownLatch(1);
            AtomicReference<Throwable> error = new AtomicReference<>();

            // For the actual confirmation, we need to make sure that no rendering thread calculations (i.e. light intensities) are pending.
            apply(latch::countDown,
                throwable ->
                {
                    error.set(throwable);
                    latch.countDown();
                });

            LOG.info("Awaiting light intensity calibration.");

            // Intentionally wait until recalibration completes:
            // should not take long and this version wants to block the UI thread to avoid race conditions.
            if (latch.await(15L, TimeUnit.SECONDS)) // max 15 second timeout.
            {
                if (error.get() == null)
                {
                    LOG.info("Light intensity calibration complete.");
                    return true;
                }
                else
                {
                    String message = "Tone calibration application failed.  The project state may not be consistent.  Please try again.";
                    LOG.error(message, error.get());
                    warning(confirmationFailed, message);
                    return false;
                }
            }
            else
            {
                String message = "Tone calibration application timed out.  The project state may not be consistent.  Please try again.";
                LOG.error(message);
                warning(confirmationFailed, message);
                return false;
            }
        }
        catch (RuntimeException e)
        {
            String failMessage = "Please ensure all fields are filled before submitting tone calibration.";
            LOG.error(failMessage);
            warning(confirmationFailed, failMessage);
            return false;
        }
        catch (InterruptedException e)
        {
            String message = "Tone calibration application interrupted.";
            LOG.error(message, e);
            warning(message, e.getMessage());
            return false;
        }
    }

    @Override
    public final boolean tryCancel()
    {
        // If the user cancels, we want to revert everything to what it was when the window is opened.
        // This involves:
        // 1) reset all settings to what they were when navigating to this page
        // 2) reset light intensity which might have been recalibrated due to primary view change and/or "infinite light sources" toggle.
        // 3) reset the tone calibration curve itself
        // 4) reset the color checker image (either the actual file reference or null to indicate use of primary view).
        if (confirmCancel())
        {
            // Try to revert light intensities first in case we're interrupted while waiting for the rendering thread.
            // There is one edge case possibility that one (or more) light intensity calibrations are pending already.
            // This should at least wait until the first one completes assuming it was also requested from this UI.
            // (If not, that's an unsupported usage; avoiding a race condition with another module is out of scope.)
            // If multiple are pending (like if the user was button mashing, or if there's automated spamming)
            // then the Rendering.runLater requests should process in the order they were added.
            // The next one should be able to grab the lock first and then the others have to wait in turn -- it should still be first-in, first-out.
            // It's also possible that one might be queued after this, but that shouldn't really be possible
            // since the UI is blocked until this finishes.  If a change does get queued, that's a problem shared by any UI element,
            // not just the ones that wait on the rendering thread.  The edge case of UI event queued after cancel is not in scope to cover,
            // and should be practically impossible unless the user is automating UI actions.
            try
            {
                awaitRevertLightIntensity();
            }
            catch (RuntimeException e)
            {
                String message = "Tone calibration cancellation failed.";
                LOG.error(message, e);
                warning(message, e.getMessage());
                return false;
            }
            catch (InterruptedException e)
            {
                String message = "Tone calibration cancellation interrupted.";
                LOG.error(message, e);
                warning(message, e.getMessage());
                return false;
            }

            // For flatfield setting
            // This is the only one that isn't recorded when the window opens
            // (instead, it's recorded when we navigate to this page from the previous one)
            // but that's OK since the flatfield setting won't have been changed by other pages
            // (and in fact it's desirable in case at some later point in time an earlier page contains another setting
            // that shouldn't be reverted by this page).
            projectSettingsManager.cancel();

            // revert the tone calibration to what it was when the page was opened.
            if (prevEncodedLuminanceValues != null && prevLinearLuminanceValues != null)
            {
                Global.io().getLoadedViewSet().setLuminanceEncoding(prevLinearLuminanceValues, prevEncodedLuminanceValues);
            }
            else
            {
                Global.io().getLoadedViewSet().clearLuminanceEncoding();
            }

            // revert color checker image selection to what it was before.
            getState().getProjectModel().setColorCheckerFile(prevColorCheckerImageFile);

            return true;
        }
        else
        {
            return false;
        }
    }

    private void registerToneWidget(Button button, TextField textField, Rectangle rectangle)
    {
        textFieldForButton.put(button, textField);
        rectangleForButton.put(button, rectangle);
        textFieldForRectangle.put(rectangle, textField);
        rectangleForTextField.put(textField, rectangle);
    }

    private static @NotNull Rectangle2D getDefaultViewport(@NotNull ZoomSafeImageView imageView)
    {
        Image image = imageView.getFullImage();
        return new Rectangle2D(0, 0, image.getWidth(), image.getHeight());
    }

    /**
     * Shows selection rectangle
     * Gets starting coordinates (anchorX & anchorY)
     * Sets selection Rectangle to default values
     * Clears selected colors
     * @param event
     */
    @FXML
    private void handleMousePressed(@NotNull MouseEvent event)
    {
        if (isSelecting) //In selection state
        {
            //Get original pressed location and set selection rectangle to visible
            selectionRectangle.setVisible(true);
            anchorX = event.getX();
            anchorY = event.getY();

            //Set selection rectangle to default values
            selectionRectangle.setTranslateX(0);
            selectionRectangle.setTranslateY(0);
            selectionRectangle.setX(anchorX);
            selectionRectangle.setY(anchorY);
            selectionRectangle.setWidth(0);
            selectionRectangle.setHeight(0);

            //Clear selected colors
            selectedColors.clear();
        }
    }

    /**
     * If in selection state will update selection rectangle with new coordinates
     * @param event
     */
    @FXML
    private void handleMouseDragged(@NotNull MouseEvent event)
    {
        if (isSelecting) // In selection state
        {
            // Current mouse locations
            double currentMouseX = event.getX();
            double currentMouseY = event.getY();

            Node imageView = imageDetailsController.getDisplayImage().getImageViewNode(); // ImageView in imageDetails

            // Takes image view coordinates and translates them to selectionPane coordinates
            Bounds imgBoundsInSelectionPane = selectionPane.sceneToLocal(imageView.localToScene(imageView.getBoundsInLocal()));

            // Max and min locations
            double imageMinX = imgBoundsInSelectionPane.getMinX();
            double imageMinY = imgBoundsInSelectionPane.getMinY();
            double imageMaxX = imgBoundsInSelectionPane.getMaxX();
            double imageMaxY = imgBoundsInSelectionPane.getMaxY();

            // Clamp starting anchor dragging coordinates
            double clampedStartX = Math.max(imageMinX, Math.min(anchorX, imageMaxX));
            double clampedStartY = Math.max(imageMinY, Math.min(anchorY, imageMaxY));

            double clampedMouseX = Math.max(imageMinX, Math.min(currentMouseX, imageMaxX));
            double clampedMouseY = Math.max(imageMinY, Math.min(currentMouseY, imageMaxY));

            // Lets selection box be in any direction always uses the min of current spot and
            // original spot to find top left position then gets width and height normally
            double boxX = Math.min(clampedStartX, clampedMouseX);
            double boxY = Math.min(clampedStartY, clampedMouseY);
            double boxWidth = Math.abs(clampedMouseX - clampedStartX);
            double boxHeight = Math.abs(clampedMouseY - clampedStartY);

            //Sets selection rectangle to the coordinates found above
            selectionRectangle.setX(boxX);
            selectionRectangle.setY(boxY);
            selectionRectangle.setWidth(boxWidth);
            selectionRectangle.setHeight(boxHeight);
        }
    }

    /**
     * If in selection state will get avg color from the selection rectangle and will give it
     * color tone then displays color to user and hides the selection rectangle
     */
    @FXML
    private void handleMouseReleased()
    {
        if (isSelecting)
        {
            Color averageColor = getAvgColorFromSelection();

            // Set the color label text
            colorLabel.setText(String.format("Selected Tone [0-255]: %d", Math.round(getGreyScaleDouble(averageColor))));

            //display average color to user
            addSelectedColor(averageColor);

            selectionRectangle.setVisible(false); //Make selection rectangle invisible again
        }
    }

    /**
     * If overlay is active, selectionPane catches mouse events.
     * If not active, ImageDetails catches mouse events
     * @param active
     */
    private void setOverlayActive(boolean active)
    {
        selectionPane.setMouseTransparent(!active); //Mouse transparency set to opposite of active

        //Also sets mouse transparency, but the method in image details reverses it again
        //So while selection pane is active, image detail not active and vis-versa
        imageDetailsController.setMouseInteractionEnabled(!active);

        if (!active)//If active is false
        {
            selectionRectangle.setVisible(false); //selection rectangle is not visible
        }
    }

    private @NotNull Color getAvgColorFromSelection()
    {
        ZoomSafeImageView imageView = imageDetailsController.getDisplayImage(); //Image details imageview

        Image image = imageView.getFullImage(); //Actual Image

        if (image == null) //If there is no image
        {
            return Color.BLACK; //Return 0 or Black
        }

        PixelReader pixelReader = image.getPixelReader();

        Rectangle2D viewport = imageView.getLogicalViewport();

        if (viewport == null)
        {
            viewport = getDefaultViewport(imageView);
        }

        // Convert selectionRectangle bounds from selectionPane into ImageView coordinates
        Bounds rectBoundsInPane = selectionRectangle.getBoundsInParent();
        Bounds rectBoundsInImg = imageView.getImageViewNode().sceneToLocal(selectionPane.localToScene(rectBoundsInPane));

        // ImageView coordinates to image pixel coordinates
        double renderedWidth = imageView.getImageViewNode().getBoundsInLocal().getWidth();
        double renderedHeight = imageView.getImageViewNode().getBoundsInLocal().getHeight();

        if (renderedWidth <= 0 || renderedHeight <= 0) //No image / clicked on something else
        {
            return Color.BLACK;
        }

        //Scale of viewport and rendered width
        double scaleX = viewport.getWidth() / renderedWidth;
        double scaleY = viewport.getHeight() / renderedHeight;

        //Pixel boundaries
        double trueStartX = viewport.getMinX() + (rectBoundsInImg.getMinX() * scaleX);
        double trueStartY = viewport.getMinY() + (rectBoundsInImg.getMinY() * scaleY);
        double trueEndX   = viewport.getMinX() + (rectBoundsInImg.getMaxX() * scaleX);
        double trueEndY   = viewport.getMinY() + (rectBoundsInImg.getMaxY() * scaleY);

        // Clamp to valid image boundaries
        int startX = Math.max(0, (int) Math.floor(trueStartX));
        int startY = Math.max(0, (int) Math.floor(trueStartY));
        int endX   = Math.min((int) Math.ceil(trueEndX), (int) image.getWidth());
        int endY   = Math.min((int) Math.ceil(trueEndY), (int) image.getHeight());

        selectedColors.clear();

        for (int posX = startX; posX < endX; posX++)
        {
            for (int posY = startY; posY < endY; posY++)
            {
                if (viewport.contains(posX, posY))
                {
                    selectedColors.add(pixelReader.getColor(posX, posY));
                }
            }
        }

        if (selectedColors.isEmpty())
        {
            LOG.warn("No pixels were selected.");
            return Color.BLACK;
        }

        return calculateAverageColor(selectedColors);
    }

    private static @NotNull Color calculateAverageColor(@NotNull Collection<Color> colors)
    {
        double redSum = 0;
        double greenSum = 0;
        double blueSum = 0;

        for (Color color : colors)
        {
            redSum += color.getRed();
            greenSum += color.getGreen();
            blueSum += color.getBlue();
        }

        int size = colors.size();
        double averageRed = redSum / size;
        double averageGreen = greenSum / size;
        double averageBlue = blueSum / size;

        return Color.color(averageRed, averageGreen, averageBlue);
    }

    private static double getGreyScaleDouble(@NotNull Color color)
    {
        //new calculation uses weighted scaling
        double redVal = color.getRed();
        double greenVal = color.getGreen();
        double blueVal = color.getBlue();

        redVal = SRGB.toLinear(redVal);
        greenVal = SRGB.toLinear(greenVal);
        blueVal = SRGB.toLinear(blueVal);

        redVal *= 0.2126729;
        greenVal *= 0.71522;
        blueVal *= 0.0721750;

        double weightedAverageColor = redVal + greenVal + blueVal;
        weightedAverageColor = SRGB.fromLinear(weightedAverageColor);
        return weightedAverageColor * 255;
    }

    //returns false if the color is null or has already been added
    private void addSelectedColor(@NotNull Color newColor)
    {
        if (sourceButton != null)
        {
            // modify appropriate text field to average greyscale value
            TextField partnerTxtField = textFieldForButton.get(sourceButton);

            // java would use the wrong overload of round() if it used a double
            Integer greyScale = Math.round((float) getGreyScaleDouble(newColor));
            assert partnerTxtField != null;
            partnerTxtField.setText(String.valueOf(greyScale));

            // without these two lines, text field would not update properly
            partnerTxtField.positionCaret(partnerTxtField.getText().length());
            partnerTxtField.positionCaret(0);

            // update square which contains the average color visual for the button
            Rectangle partnerRectangle = rectangleForButton.get(sourceButton);
            updateFinalSelectRect(partnerRectangle);

            // auto-apply if possible
            tryApply();

            sourceButton.getStyleClass().remove("button-selected");
            sourceButton.setText(DEFAULT_BUTTON_TEXT);
            sourceButton = null;

            isSelecting = false;

            setOverlayActive(false);
        }
    }

    private void updateFinalSelectRect(@NotNull Rectangle rect)
    {
        // when a text field is updated, update the rectangle beside it
        TextField txtField = textFieldForRectangle.get(rect);

        double greyScale;
        if (txtField == null)
        {
            greyScale = 0;
        }
        else
        {
            try
            {
                greyScale = Integer.parseInt(txtField.getText());
            }
            catch (NumberFormatException e)
            {
                greyScale = 0;
            }
        }

        if (greyScale > 255)
        {
            greyScale = 255;
        }

        if (greyScale < 0)
        {
            greyScale = 0;
        }

        double val = greyScale / 255;
        rect.setFill(new Color(val, val, val, 1));
        rect.setVisible(true);
    }

    @FXML
    private void updatesFromTextField(@NotNull KeyEvent event)
    {
        //whenever a text field is updated, update its partner color rectangle and change the visibility of the Apply button
        //if all text fields contain valid info, make the Apply button functional
        //if not, make the button not functional
        TextField sourceTxtField = (TextField) event.getSource();
        updateFinalSelectRect(rectangleForTextField.get(sourceTxtField));

        tryApply();
    }

    /**
     * Waits for light intensity recalibration to finish on the rendering thread.
     * @throws InterruptedException
     */
    private void apply(@NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        applyLuminanceEncoding();

        // light intensities depend on whether inverse-square attenuation is enabled
        recalibrateLightIntensity(finishedCallback, errorCallback);
    }

    private void tryApply()
    {
        try
        {
            apply(() -> {}, EyedropperController::logApplyError);
        }
        catch (RuntimeException e)
        {
            logApplyError(e);
        }
    }

    private static void logApplyError(Throwable e)
    {
        LOG.error("Error occurred while auto-applying tone calibration settings.", e);
    }

    private void applyLuminanceEncoding()
    {
        // Always safe to run this synchronously.
        if (useCurveCheckbox.selectedProperty().get())
        {
            Global.io().getLoadedViewSet().setLuminanceEncoding(
                LINEAR_LUMINANCE_VALUES,
                new byte[]
                    {
                        (byte) Integer.parseInt(txtField1.getText()),
                        (byte) Integer.parseInt(txtField2.getText()),
                        (byte) Integer.parseInt(txtField3.getText()),
                        (byte) Integer.parseInt(txtField4.getText()),
                        (byte) Integer.parseInt(txtField5.getText()),
                        (byte) Integer.parseInt(txtField6.getText())
                    });
        }
        else
        {
            // tone curve is disabled
            Global.io().getLoadedViewSet().clearLuminanceEncoding();
        }
    }

    private void recalibrateLightIntensity(@NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        synchronized (lightIntensitiesPending)
        {
            // Make sure that we don't already have a recalibration in progress.
            if (lightIntensitiesPending.compareAndSet(false, true))
            {
                Global.io().recalibrateLightIntensity(
                    () ->
                    {
                        finishedCallback.run();
                        lightIntensitiesPending.set(false);
                    },
                    throwable ->
                    {
                        errorCallback.accept(throwable);
                        lightIntensitiesPending.set(false);
                    });
            }
            else
            {
                // Try again next time the rendering thread ticks.
                Rendering.runLater(() -> recalibrateLightIntensity(finishedCallback, errorCallback));
            }
        }
    }

    private void awaitRevertLightIntensity() throws InterruptedException
    {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean lock = new AtomicBoolean(false);

        // Always run this on the rendering thread even if there doesn't appear to be an ongoing light intensity calibration,
        // because there could theoretically be a race condition where the light intensity calculation is queued but hasn't run yet.
        // So long as this is also running on the rendering thread we should be good since
        // this method will block any subsequence UI interactions until the reversion completes.
        Rendering.runLater(() -> revertLightIntensity(latch::countDown, lock));

        LOG.info("Reverting light intensity calibration.");

        // Intentionally wait until recalibration completes:
        // should not take long and this version wants to block the UI thread to avoid race conditions.
        if (!latch.await(15L, TimeUnit.SECONDS)) // max 15 second timeout.
        {
            if (lock.compareAndSet(false, true))
            {
                throw new IllegalStateException(
                    "Light intensity reversion timed out.  The project state may no longer be consistent.  Please try again.");
            }

            // If the lock was set to true, it apparently ran after all, go through the loop again, but await again to double-check.
            latch.await(15L, TimeUnit.SECONDS);

            // After 15 more seconds, if it's started but not finished we give up and state is just undefined.
        }

        LOG.info("Light intensity calibration reverted.");
    }

    private void revertLightIntensity(@NotNull Runnable finishedCallback, @NotNull AtomicBoolean lock)
    {
        synchronized (lightIntensitiesPending)
        {
            // Make sure that we don't already have a recalibration in progress.
            if (lightIntensitiesPending.compareAndSet(false, true))
            {
                // If it timed out, don't try to proceed.
                if (lock.compareAndSet(false, true))
                {
                    try
                    {
                        ViewSet viewSet = Global.io().getLoadedViewSet();

                        // revert light intensity
                        for (int i = 0; i < prevLightIntensities.length; i++)
                        {
                            viewSet.setLightIntensity(i, prevLightIntensities[i]);
                        }
                    }
                    finally
                    {
                        finishedCallback.run();
                        lightIntensitiesPending.set(false);
                    }
                }
                else
                {
                    LOG.warn("Light intensity reversion cancelled by timeout");
                    lightIntensitiesPending.set(false);
                }
            }
            else
            {
                // Try again next time the rendering thread ticks.
                Rendering.runLater(() -> revertLightIntensity(finishedCallback, lock));
            }
        }
    }

    @FXML
    private void enterColorSelectionMode(@NotNull ActionEvent actionEvent)
    {
        if (sourceButton != null)
        {
            // In case we were already selecting a different patch?
            sourceButton.getStyleClass().remove("button-selected");
            sourceButton.setText(DEFAULT_BUTTON_TEXT);
        }

        //change text of button to indicate selection
        sourceButton = (Button) actionEvent.getSource();
//        resetButtonsText();

        sourceButton.setText("Draw to select...");

        sourceButton.getStyleClass().add("button-selected");

        isSelecting = true;
        setOverlayActive(true);
    }

    private void refreshToneValueTextFields(@NotNull DoubleUnaryOperator luminanceEncoding)
    {
        // Calculate starting encoded luminance values and remember them so we can cancel.
        byte[] newEncodedLuminanceValues = new byte[LINEAR_LUMINANCE_VALUES.length];
        for (int i = 0; i < LINEAR_LUMINANCE_VALUES.length; i++)
        {
            newEncodedLuminanceValues[i] = (byte) Math.round(luminanceEncoding.applyAsDouble(LINEAR_LUMINANCE_VALUES[i]));
        }

        // Put values into text fields.
        // encoded luminance values are essentially unsigned bytes but will be interpreted as signed unless we're explicit about it.
        txtField1.setText(Integer.toString(0x00FF & newEncodedLuminanceValues[0]));
        txtField2.setText(Integer.toString(0x00FF & newEncodedLuminanceValues[1]));
        txtField3.setText(Integer.toString(0x00FF & newEncodedLuminanceValues[2]));
        txtField4.setText(Integer.toString(0x00FF & newEncodedLuminanceValues[3]));
        txtField5.setText(Integer.toString(0x00FF & newEncodedLuminanceValues[4]));
        txtField6.setText(Integer.toString(0x00FF & newEncodedLuminanceValues[5]));
    }

    private static boolean hasValidIOModel()
    {
        return Global.io().hasLoadedRenderable();
    }

    @FXML
    private void selectImage(@NotNull ActionEvent actionEvent)
    {
        if (showMultiImageWarning)
        {
            ButtonType cancel = new ButtonType("Cancel", ButtonData.LEFT);
            Alert alert = new Alert(AlertType.WARNING,
                "Warning: using multiple images for tone calibration can result in inconsistencies in tone interpretation.  To be used for advanced workflows only.",
                ButtonType.OK, cancel);
            alert.setGraphic(null);
            var result = alert.showAndWait();
            if (result.isEmpty() || !result.get().equals(ButtonType.OK))
            {
                // User cancelled; do not select a new image
                return;
            }
            else
            {
                // User confirmed; do not show warning again while this controller is active.
                showMultiImageWarning = false;
            }
        }

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Choose Image File");
        fileChooser.getExtensionFilters().add(new ExtensionFilter("Image Files", VALID_EXTENSIONS));
        fileChooser.setInitialDirectory(RecentProjects.getInstance().getMostRecentDirectory());

        ViewSet viewSet = Global.io().getLoadedViewSetOrNull();
        if (viewSet == null)
        {
            Alert alert = new Alert(AlertType.ERROR, "Please load a model before performing tone calibration.");
            alert.setGraphic(null);
            alert.show();
        }
        else
        {
            View view = viewSet.getRepresentativeView();
            if (view != null)
            {
                fileChooser.setInitialDirectory(view.getFullResImageFile().getParentFile());
            }

            Stage stage = (Stage) ((Node) actionEvent.getSource()).getScene().getWindow();
            File file = fileChooser.showOpenDialog(stage);

            if (file != null)
            {
                setImage(file);

                // This saves the file to the location path listed
                try
                {
                    getState().getProjectModel().setColorCheckerFile(new File(file.getPath()));
                }
                catch (RuntimeException e)
                {
                    String couldNotSetFile = "Could not set file";
                    LOG.error(couldNotSetFile);
                    warning("Could not set file", "The color checker image could not be selected.");
                }
            }
        }
    }

    private void setImage(@Nullable File file)
    {
        if (file != null)
        {
            RecentProjects.getInstance().setMostRecentDirectory(file.getParentFile());
            selectedFile.set(new Image(file.toURI().toString()));
            imageDetailsController.setImage(file.getPath());

            // update buttons
            chooseImageButton.setVisible(false);
            chooseNewImageButton.setVisible(true);
        }
    }

    public final void reset()
    {
        // Clear tonemapping and reset text fields to a standard curve
        Global.io().getLoadedViewSet().clearLuminanceEncoding();
        refreshToneValueTextFields(new SampledLuminanceEncoding().getEncodeFunction());

        // Disable curve
        useCurveCheckbox.setSelected(false);

        // Enable distance compensation (i.e. disable "infinite light sources") by default
        distanceCompensationCheckbox.setSelected(true);

        projectSettingsManager.resetSettingsToDefaults(); // reset flatfield setting
    }
}
