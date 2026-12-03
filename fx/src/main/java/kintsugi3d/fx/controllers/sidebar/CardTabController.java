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

package kintsugi3d.fx.controllers.sidebar;

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ScrollPane.ScrollBarPolicy;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import kintsugi3d.builder.state.cards.ProjectDataCard;
import kintsugi3d.fx.internal.ObservableCardsModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public class CardTabController
{
    private static final Logger LOG = LoggerFactory.getLogger(CardTabController.class);

    @FXML private VBox tab;
    @FXML private TextField searchbar;
    @FXML private VBox vbox;
    @FXML private ScrollPane scrollpane;
    @FXML private Label countLabel;
    @FXML private Button openFilePathButton;
    @FXML private Button copyFilePathButton;
    @FXML private Label filePathLabel;
    @FXML private Label locationLabel;
    @FXML private HBox filePathHBox;
    @FXML private VBox buttonBox;

    private double scrollPosition = 0;
    private @Nullable @Nullable String path;

    private final ObservableList<CardController> cardControllers = FXCollections.observableArrayList();
    private final FilteredList<CardController> searchList = new FilteredList<>(cardControllers);

    private ObservableCardsModel<?> cardsModel;

    private boolean isDragging = false;
    private boolean scrollbarLockedDuringDrag = false;
    private double scrollbarActivationWidth = -1;

    private static final double SCROLLBAR_WIDTH = 15.0;
    private static final double SCROLLBAR_RELEASE_MARGIN = 5.0;
    private static final double WIDTH_TOLERANCE = 2.0;
    private double lastSidebarWidth = -1;

    public final void init(@SuppressWarnings("ParameterHidesMemberVariable") @NotNull ObservableCardsModel<?> cardsModel)
    {
        this.cardsModel = cardsModel;

        ActionButtonFactory.createActionButtons(cardsModel.getGlobalActions(), buttonBox,
            "tab-button", "tab-separator");

        Collection<VBox> displayCards = new ArrayList<>(cardsModel.getCardList().size());

        try
        {
            for (ProjectDataCard card : cardsModel.getCardList())
            {
                CardController newCardController = createDataCard(card);
                cardControllers.add(newCardController);
                displayCards.add(newCardController.getCard());
            }

            // Add all at once to avoid repeated listener triggers.
            vbox.getChildren().addAll(displayCards);
        }
        catch (IOException e)
        {
            cardLoadError(e);
        }

        createListeners();
        updateSummary();

        /*
        if the tab was created with a null filepath
        the file path buttons and locations will not show
         */
        Platform.runLater(() ->
        {
            if (cardsModel.getPath() != null)
            {
                filePathHBox.setVisible(true);
                filePathHBox.setManaged(true);
            }
            else
            {
                filePathHBox.setVisible(false);
                filePathHBox.setManaged(false);
            }
        });

        /*
        creates double that has the total pixel space between middle of the window and
        the end of the window that is NOT covered by the buttons. Using that information
        it binds the width of the button with appropriate size.
        */
        double totalPixelSpacing = 15.0;
        double pixelSpacing = totalPixelSpacing / 2.0;

        openFilePathButton.prefWidthProperty().bind(tab.widthProperty().multiply(0.25).subtract(pixelSpacing));
        copyFilePathButton.prefWidthProperty().bind(tab.widthProperty().multiply(0.25).subtract(pixelSpacing));
        filePathLabel.maxWidthProperty().bind(tab.widthProperty().multiply(0.50).subtract(locationLabel.widthProperty()).subtract(25));
    }

    public final void initialize()
    {
        // Listener to detect scroll bar
        scrollpane.viewportBoundsProperty().addListener((obs, oldBounds, newBounds) ->
        {
            // Only need to respond if we're dragging and scrollbar is not locked
            if (isDragging && !scrollbarLockedDuringDrag)
            {
                // Old and new widths
                double oldWidth = oldBounds.getWidth();
                double newWidth = newBounds.getWidth();

                if (oldWidth > 0 && newWidth > 0) // Check for negative widths
                {
                    double viewportShrink = oldWidth - newWidth; // amount changed

                    // If viewport lost about the amount of width of the scrollbar
                    if (viewportShrink >= (SCROLLBAR_WIDTH - WIDTH_TOLERANCE))
                    {
                        scrollbarLockedDuringDrag = true; //Locks scrollbar

                        // Gets the last sidebar width
                        scrollbarActivationWidth = lastSidebarWidth;

                        // Makes scroll bar always appear
                        scrollpane.setVbarPolicy(ScrollBarPolicy.ALWAYS);
                    }
                }
            }
        });
    }

    /**
     * This method will assign last sidebar width with the new width and will also attempt to
     * change the scroll bar back to as needed during drag
     * @param width
     */
    public final void onSidebarWidthChanged(double width)
    {
        lastSidebarWidth = width; //Assigns last width with param width

        if (!isDragging || !scrollbarLockedDuringDrag) //If not locked or if not dragged, exit
        {
            return;
        }

        //release width is assigned with release margin scrollbar width and the activation width
        double releaseWidth = scrollbarActivationWidth + SCROLLBAR_WIDTH + SCROLLBAR_RELEASE_MARGIN;

        //TODO: I suspect this is where the problem is for the scroll bar not disappearing during
        //TODO: drag, but I don't have enough time to work on it
        if (width >= releaseWidth)
        {
            scrollbarLockedDuringDrag = false;
            scrollbarActivationWidth = -1;

            Platform.runLater(()->scrollpane.setVbarPolicy(ScrollBarPolicy.AS_NEEDED));
        }
    }

    /**
     * Assigns is dragging to true
     */
    public final void onDragStarted()
    {
        isDragging = true;
    }

    /**
     * Assigns is dragging to false
     * If scroll bar is locked it will unlock and make scroll bar as needed
     */
    public final void onDragEnded()
    {
        isDragging = false;

        if (scrollbarLockedDuringDrag)
        {
            scrollbarLockedDuringDrag = false;
            scrollbarActivationWidth = -1;

            scrollpane.setVbarPolicy(ScrollBarPolicy.AS_NEEDED);
        }
    }

    private void updateSummary()
    {
        int totalCardCount = cardsModel.getCardList().size();
        int disabledCardCount = cardsModel.getDisabledCardCount();

        String summary;
        if (disabledCardCount == 0)
        {
            summary = String.format("%d %s ", totalCardCount, cardsModel.getLabel());
        }
        else
        {
            summary = String.format("%d %s (%d Disabled)", totalCardCount, cardsModel.getLabel(), disabledCardCount);
        }
        countLabel.setText(summary);

        //sets filePathLabel with current path, also creates tooltip with the path
        Platform.runLater(() ->{
            findFilePath();
            filePathLabel.setText(path);
            Tooltip tooltip = new Tooltip(path);
            tooltip.setShowDelay(Duration.millis(100));
            filePathLabel.setTooltip(tooltip);
        });
    }

    private @NotNull CardController createDataCard(@NotNull ProjectDataCard card) throws IOException
    {
        FXMLLoader loader = new FXMLLoader();
        loader.setLocation(getClass().getResource("/fxml/main/leftpanel/DataCard.fxml"));
        loader.load();
        CardController newCardController = loader.getController();
//            newCardController.setCardVisibility(false);
        newCardController.init(cardsModel, card);
        return newCardController;
    }

    private static void cardLoadError(IOException e)
    {
        LOG.error("Could not load DataCard.fxml!", e);
    }

    public final void setVisible(boolean visibility)
    {
        tab.setVisible(visibility);
        tab.setManaged(visibility);
    }

    /**
     * Does not recreate the listener!!!
     */
    public final void reloadCardList()
    {
        try
        {
            vbox.getChildren().clear();
            cardControllers.clear();
            for (ProjectDataCard card : cardsModel.getCardList())
            {
                cardControllers.add(createDataCard(card));
            }
        }
        catch (IOException e)
        {
            cardLoadError(e);
        }

        updateSummary();
    }

    private void createListeners()
    {
        cardsModel.getCardList().addListener((ListChangeListener<ProjectDataCard>) change ->
        {
            try
            {
                while (change.next())
                {
                    // Don't need to handle permutations since the cardList is just a simple ObservableList that should never fire permutation changes.
                    if (change.wasReplaced() && change.getTo() - change.getFrom() == change.getRemovedSize())
                    {
                        // Optimized replacement without shifting for a replacement when # added == # removed
                        for (int i = change.getFrom(); i < change.getTo(); i++)
                        {
                            ProjectDataCard card = cardsModel.getCardList().get(i);
                            cardControllers.get(i).refresh(card);

                            // Collapse card if disabled.
                            if (!card.isEnabled())
                            {
                                cardsModel.collapseCard(card.getCardId());
                            }
                        }
                    }
                    else
                    {
                        if (change.wasRemoved())
                        {
                            for (int i = 0; i < change.getRemovedSize(); i++)
                            {
                                cardControllers.remove(change.getFrom());
                            }
                        }

                        if (change.wasAdded())
                        {
                            for (int i = change.getFrom(); i < change.getTo(); i++)
                            {
                                ProjectDataCard card = cardsModel.getCardList().get(i);
                                cardControllers.add(i, createDataCard(card));
                            }
                        }
                    }
                }

                // Simple check to make sure the lists are still in sync after intended change.
                if (cardsModel.getCardList().size() != cardControllers.size())
                {
                    // Shouldn't really every happen if things are working properly, but as a fallback, try to refresh the whole list.
                    // (This will probably also fail if anything is failing, and will effectively empty the list which is better than inconsistent state.)
                    reloadCardList();
                }
            }
            catch (IOException e)
            {
                cardLoadError(e);

                // Again, this is a last-ditch effort to fix things but will probably just clear out the list.
                reloadCardList();
            }

            updateSummary();
        });

        searchList.addListener((ListChangeListener<CardController>) change ->
        {
            while (change.next())
            {
                if (change.wasPermutated()) // Permutations could happen if we implement sorting at some point
                {
                    // Copy original cards into a temporary list.
                    List<Node> originalCards = new ArrayList<>(vbox.getChildren().subList(change.getFrom(), change.getTo()));

                    // Copy back into the vbox in permutated order.
                    for (int oldIndex = change.getFrom(); oldIndex < change.getTo(); oldIndex++)
                    {
                        vbox.getChildren().set(change.getPermutation(oldIndex), originalCards.get(oldIndex - change.getFrom()));
                    }
                }
                else if (change.wasReplaced() && change.getTo() - change.getFrom() == change.getRemovedSize())
                {
                    // Optimized replacement without shifting for a replacement when # added == # removed
                    for (int i = change.getFrom(); i < change.getTo(); i++)
                    {
                        CardController cardController = change.getList().get(i);
                        vbox.getChildren().set(i, cardController.getCard());
                    }
                }
                else
                {
                    if (change.wasRemoved())
                    {
                        for (int i = 0; i < change.getRemovedSize(); i++)
                        {
                            vbox.getChildren().remove(change.getFrom());
                        }
                    }

                    if (change.wasAdded())
                    {
                        for (int i = change.getFrom(); i < change.getTo(); i++)
                        {
                            CardController cardController = change.getList().get(i);
                            vbox.getChildren().add(i, cardController.getCard());
                        }
                    }
                }
            }

            updateSummary();
        });

        // Fires when scrolling. Updates Viewport Visibility
        scrollpane.vvalueProperty().addListener((ChangeListener<? super Number>) (observableValue, oldValue, newValue) ->
        {
            scrollPosition = newValue.doubleValue();
            updateViewportVisibility();
        });

        // Search Bar Listener
        searchbar.textProperty().addListener((observable, oldValue, newValue) ->
            searchList.setPredicate(controller ->
            {
                // If search text is empty, display all items
                return controller.doesTitleContainString(newValue.toLowerCase(Locale.ROOT));
            }));

        // Updates the scrollpane after a datacard is added, removed, collapsed, etc.
        vbox.heightProperty().addListener(change -> updateViewportVisibility());

        // Fires when the viewport is resized
        scrollpane.viewportBoundsProperty().addListener(change -> updateViewportVisibility());
    }

    public final void updateViewportVisibility()
    {
        double viewportHeight = scrollpane.getViewportBounds().getHeight();
        double contentHeight = vbox.getHeight();
        double scrollPointer = scrollPosition * contentHeight;

        for (int i = 0; i < searchList.size(); i++)
        {
            Bounds cardY = vbox.getChildren().get(i).getBoundsInParent();
            boolean inScrollRange = cardY.getMinY() < scrollPointer + viewportHeight && cardY.getMaxY() > scrollPointer - viewportHeight;
            searchList.get(i).setCardVisibility(inScrollRange);
        }
    }

    /**
     * When Open file path button is called, this method is activated and will open file
     * explorer with the path for that particular tab.
     */
    public final void openFilePath()
    {
        findFilePath();
        try
        {
            if (path != null)
            {
                File folder = new File(path);

                if (folder.exists())
                {
                    Desktop.getDesktop().open(folder);
                }
                else
                {
                    LOG.error("The folder does not exist: {}", folder);
                }
            }
        }
        catch (IOException e)
        {
            LOG.error("Error opening file path: {}", path, e);
        }
    }

    /**
     * Similar to openFilePath, but instead of opening file explorer it
     * copies path to clipboard
     */
    public final void copyFilePath()
    {
        findFilePath();

        if (path != null){

            File folder = new File(path);

            if (folder.exists())
            {
                Transferable stringSelection = new StringSelection(path);
                Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
                clipboard.setContents(stringSelection, null);
            }
            else
            {
                LOG.error("The folder does not exist.");
            }
        }
    }

    /**
     * Uses cardsModel to get the file path for that tab
     * Does not return anything, assigns path with file path
     */
    private void findFilePath()
    {
        path = cardsModel.getPath();
    }

    /**
     * Calls card.updateCheckBox() on every CardController. The method will set the checkboxes to
     * deselect state.
     */
    public final void updateCardCheckBoxes()
    {
        for (CardController card : cardControllers) // Each card in cardControllers
        {
            card.updateCheckBox();
        }
    }
}
