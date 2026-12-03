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

import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

public abstract class SelectionPageController<T, PageType extends Page<?, ?>> extends PageControllerBase<T, PageType>
{
    private static final double BUTTON_MIN_WIDTH = 400.0;
    private static final String[] BUTTON_STYLE_CLASSES = { "wireframeSubtitle", "toggleButtonLarge" };
    private static final Insets BUTTON_INSETS = new Insets(16.0);

    @FXML private Label promptLabel;
    @FXML private VBox optionsRoot;
    @FXML private VBox rootNode;

    private final ToggleGroup toggleGroup = new ToggleGroup();

    private Map<Toggle, Selection> toggleMapping;

    @Override
    public final Region getRootNode()
    {
        return rootNode;
    }

    @Override
    public final void initPage()
    {
        getCanAdvanceObservable().bind(toggleGroup.selectedToggleProperty().isNotNull());

        if (alwaysConfirms())
        {
            setCanConfirm(true);
        }
    }

    @Override
    public final void refresh()
    {
        ToggleButton prevSelected = (ToggleButton) toggleGroup.getSelectedToggle();
        String prevSelectedName = null;
        if (prevSelected != null)
        {
            prevSelectedName = prevSelected.getText();
        }

        promptLabel.setText(getPrompt());

        // Clear and repopulate
        toggleGroup.getToggles().clear();
        optionsRoot.getChildren().clear();

        Set<Entry<String, Selection>> choices = getChoices();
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

            if (choice.getKey().equals(prevSelectedName))
            {
                toggleGroup.selectToggle(button);
            }

            toggleMapping.put(button, choice.getValue());
        }

        toggleGroup.selectedToggleProperty().addListener((observable, oldValue, newValue) ->
            onSelectedToggleChanged(newValue, toggleMapping.get(newValue)));

        // Apply subclass refresh behavior.
        for (var choice : choices)
        {
            choice.getValue().onRefresh();
        }
    }

    @Override
    public final boolean tryAdvance()
    {
        toggleMapping.get(toggleGroup.getSelectedToggle()).advanceAsSelection();
        return true;
    }

    public final void deselect()
    {
        toggleGroup.selectToggle(null);
    }

    private void onSelectedToggleChanged(@NotNull Toggle button, Selection selection)
    {
        if (button.isSelected())
        {
            selection.onSelect();
        }
        else
        {
            onDeselect();
        }
    }

    /**
     * Can be overridden to add functionality when a selection is deselected.
     */
    @SuppressWarnings("NoopMethodInAbstractClass")
    protected void onDeselect()
    {
    }

    /**
     * Gets the prompt text displayed at the top of the window.
     * @return
     */
    protected abstract String getPrompt();

    /**
     * Gets the choices available, represented as buttons in the UI.
     * @return
     */
    protected abstract Set<Entry<String, Selection>> getChoices();

    /**
     * Gets whether this page should allow confirmation regardless of the user choice.
     * @return
     */
    protected abstract boolean alwaysConfirms();
}
