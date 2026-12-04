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

package kintsugi3d.fx.controllers.paged;

import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;

public abstract class SelectionPageController<T, PageType extends Page<?, ?>> extends PageControllerBase<T, PageType>
{
    private static final double BUTTON_MIN_WIDTH = 400.0;
    private static final String[] BUTTON_STYLE_CLASSES = {"wireframeSubtitle", "toggleButtonLarge"};
    private static final Insets BUTTON_INSETS = new Insets(16.0);

    @FXML
    private Label promptLabel;
    @FXML
    private VBox optionsRoot;
    @FXML
    private VBox rootNode;
    @FXML
    private Label selectionDetailsLabel;

    private final ToggleGroup toggleGroup = new ToggleGroup();

    private @NotNull Map<Toggle, Selection> toggleMapping = Map.of();

    @Override
    public final Region getRootNode()
    {
        return rootNode;
    }

    @Override
    public final void initPage()
    {
        getCanAdvanceObservable().bind(toggleGroup.selectedToggleProperty().isNotNull());

        if (canBeConfirmation())
        {
            setCanConfirm(true);
        }

        toggleGroup.selectedToggleProperty().addListener((observable, oldValue, newValue) ->
            onSelectedToggleChanged(newValue, newValue == null ? null : toggleMapping.get(newValue)));
    }

    @Override
    public final void refresh()
    {
        ToggleButton prevSelectedToggle = (ToggleButton) toggleGroup.getSelectedToggle();
        String prevSelectedName = null;
        if (prevSelectedToggle != null)
        {
            prevSelectedName = prevSelectedToggle.getText();
        }

        promptLabel.setText(getPrompt());

        // Clear and repopulate
        toggleGroup.getToggles().clear();
        optionsRoot.getChildren().clear();

        List<Entry<String, Selection>> choices = getChoices();
        toggleMapping = new HashMap<>(choices.size());

        for (var choice : choices)
        {
            // create button
            ToggleButton button = new ToggleButton();
            button.setText(choice.getKey());
            button.setMinWidth(BUTTON_MIN_WIDTH);
            button.getStyleClass().addAll(BUTTON_STYLE_CLASSES);
            button.setPadding(BUTTON_INSETS);

            button.setDisable(!choice.getValue().isEnabled());

            // create anchor pane
            AnchorPane anchorPane = new AnchorPane();
            anchorPane.getChildren().add(button);
            AnchorPane.setTopAnchor(button, 0.0);
            AnchorPane.setBottomAnchor(button, 0.0);
            AnchorPane.setLeftAnchor(button, 0.0);
            AnchorPane.setRightAnchor(button, 0.0);

            // add to root node and button group
            optionsRoot.getChildren().add(anchorPane);
            toggleGroup.getToggles().add(button);

            toggleMapping.put(button, choice.getValue());

            if (prevSelectedName != null)
            {
                // Was previously selected last time the page was opened (within the window's lifetime).
                if (choice.getKey().equals(prevSelectedName))
                {
                    toggleGroup.selectToggle(button);
                }
            }
            else if (Objects.equals(getInitialSelection(), choice.getValue()))
            {
                // None previously selected, but a default is specified by the subclass.
                toggleGroup.selectToggle(button);
            }
        }

        // Apply subclass refresh behavior.
        for (var choice : choices)
        {
            choice.getValue().onRefresh();
        }
    }

    @Override
    public final boolean tryAdvance()
    {
        return toggleMapping.get(toggleGroup.getSelectedToggle()).tryAdvanceAsSelection();
    }

    public final void deselect()
    {
        toggleGroup.selectToggle(null);
    }

    private void onSelectedToggleChanged(@Nullable Toggle button, @Nullable Selection selection)
    {
        if (button != null && button.isSelected())
        {
            if (selection != null && selection.trySelect())
            {
                // Refresh details label
                String details = selection.getDetails();
                if (details != null)
                {
                    selectionDetailsLabel.setText(details);
                    selectionDetailsLabel.setVisible(true);
                }
                else
                {
                    selectionDetailsLabel.setVisible(false);
                }
            }
        }
        else
        {
            onDeselect();
            selectionDetailsLabel.setVisible(false);
        }
    }

    @SuppressWarnings("DesignForExtension")
    protected @Nullable Selection getInitialSelection()
    {
        return null;
    }

    /**
     * Can be overridden to add functionality when a selection is deselected.
     */
    @SuppressWarnings("NoopMethodInAbstractClass")
    protected void onDeselect()
    {
    }

    @SuppressWarnings("DesignForExtension")
    protected boolean canBeConfirmation()
    {
        return false;
    }

    /**
     * Gets the prompt text displayed at the top of the window.
     *
     * @return
     */
    protected abstract String getPrompt();

    /**
     * Gets the choices available, represented as buttons in the UI.
     *
     * @return
     */
    protected abstract List<Entry<String, Selection>> getChoices();
}
