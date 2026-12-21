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
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import kintsugi3d.fx.util.StaticUtilities;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.Map.Entry;
import java.util.stream.Collectors;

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

        // Tooltip in case text is truncated.
        Tooltip tooltip = new Tooltip();
        StaticUtilities.makeTooltipWrappable(tooltip);
        tooltip.textProperty().bind(selectionDetailsLabel.textProperty());
        selectionDetailsLabel.setTooltip(tooltip);

        onInitPage();
    }

    private void initializeChoices(@NotNull Collection<Entry<String, Selection>> choices)
    {
        // Make sure page is empty before populating.
        toggleGroup.getToggles().clear();
        optionsRoot.getChildren().clear();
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

            if (Objects.equals(getInitialSelection(), choice.getValue()))
            {
                // None previously selected, but a default is specified by the subclass.
                toggleGroup.selectToggle(button);
            }
        }
    }

    @Override
    public final void refresh()
    {
        // Set prompt (title) text
        promptLabel.setText(getPrompt());

        List<Entry<String, Selection>> choices = getChoices();

        // Make sure the choices are populated and haven't changed.
        if (!toggleGroup.getToggles().isEmpty() &&
            choices.stream().map(Entry::getKey)
                .collect(Collectors.toSet())
                .equals(
                    toggleMapping.keySet().stream()
                        .filter(Labeled.class::isInstance)
                        .map(toggle -> ((Labeled) toggle).getText()).collect(Collectors.toSet())))
        {
            // Just update disabled state if the choices are still the same.
            for (var toggle : toggleGroup.getToggles())
            {
                Selection choice = toggleMapping.get(toggle);

                if (!choice.isEnabled() && toggle.isSelected())
                {
                    // Deselect the toggle if it's now disabled.
                    toggleGroup.selectToggle(null);
                }

                // Disable (grey-out) the button if disabled.
                if (toggle instanceof Node)
                {
                    ((Node) toggle).setDisable(!choice.isEnabled());
                }

                // Apply implementation-specific refresh behavior.
                choice.onRefresh();
            }
        }
        else
        {
            // This needs to happen in refresh() since choices might not be ready in initPage(),
            // but we don't want it to change all the buttons once it's been initialized once.
            // It also may be needed if choices change within the flow of an experience.
            initializeChoices(choices);

            for (var choiceEntry : choices)
            {
                // Apply implementation-specific refresh behavior.
                choiceEntry.getValue().onRefresh();
            }
        }

        // Global refresh behavior defined by subclass.
        onRefresh();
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
     * Can be overridden to add functionality when the page is initialized.
     */
    @SuppressWarnings("NoopMethodInAbstractClass")
    protected void onInitPage()
    {
    }

    /**
     * Can be overridden to add functionality when the page is refreshed.
     */
    @SuppressWarnings("NoopMethodInAbstractClass")
    protected void onRefresh()
    {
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
