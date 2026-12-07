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

package kintsugi3d.fx.controllers.modals.viewselect;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.beans.binding.StringExpression;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Paint;
import javafx.scene.text.Text;
import kintsugi3d.builder.io.imageset.ImageIdentifier;
import kintsugi3d.builder.io.imageset.ImageSetInfo;
import kintsugi3d.fx.controllers.paged.DataReceiverPageControllerBase;
import kintsugi3d.fx.controllers.sidebar.SearchableTreeView;
import kintsugi3d.fx.util.ScrollBarHelper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

public abstract class ViewSelectController extends DataReceiverPageControllerBase<ViewSelectable>
{
    //TODO: --> "INFO: index exceeds maxCellCount. Check size calculations for class javafx.scene.control.skin.TreeViewSkin$1"
    //suppress warning?

    private static final int THUMBNAIL_SIZE = 30;
    private static final TreeItem<String> NONE_ITEM = new TreeItem<>("Keep Imported Orientation");

    private final ImageSelectionCache cache = new ImageSelectionCache();

    private ImageSelectionLoadManager loadManager;

    @FXML private TreeView<String> chunkTreeView;
    @FXML private ImageView primaryImgView;
    @FXML private Text imgViewText;
    @FXML private TextField imgSearchTxtField;
    @FXML private CheckBox regexMode;
    @FXML private Pane orientationControls;
    @FXML private Label hintTextLabel;
    @FXML private Pane hostPane;

    private @Nullable ViewSelectable newData;
    private @Nullable ViewSelectable data;

    private StringBinding selectedViewName;

    protected abstract String getHintText();

    protected abstract boolean canRotateView();

    protected abstract boolean canSelectNullView();

    @Override
    public final Region getRootNode()
    {
        return hostPane;
    }

    protected final double getPrimaryViewRotation()
    {
        return primaryImgView.getRotate();
    }

    private @NotNull ViewSelectable validateData()
    {
        return Objects.requireNonNull(data, "View selection data missing.");
    }

    @Override
    public final void initPage()
    {
        loadManager = new ImageSelectionLoadManager(
            imageName -> new ImageSelectionLoader(
                imageName,
                new ImageSelectionPreview(primaryImgView, imgViewText, cache),
                validateData().getImageSetInfo()));

        //TODO: temp hack to make text visible, need to change textflow css?
        imgViewText.setFill(Paint.valueOf("white"));

        hintTextLabel.setText(getHintText());
        orientationControls.setVisible(canRotateView());

        chunkTreeView.getSelectionModel().selectedIndexProperty()
            .addListener((a, b, c) -> selectImageInTreeView());

        selectedViewName = Bindings.createStringBinding(() ->
            {
                var selection = chunkTreeView.getSelectionModel().getSelectedItem();
                if (selection != null && !NONE_ITEM.equals(selection))
                {
                    return selection.getValue();
                }
                else
                {
                    //noinspection ReturnOfNull
                    return null;
                }
            },
            chunkTreeView.getSelectionModel().selectedItemProperty());

        setCanAdvance(true);
        ScrollBarHelper.scrollbarFix(chunkTreeView);

        onInit();
    }

    /**
     * Override in a subclass to implement additional initialization.
     */
    @SuppressWarnings("NoopMethodInAbstractClass")
    protected void onInit()
    {
    }

    @Override
    public final void refresh()
    {
        if (newData != null && !newData.equals(data))
        {
            // check if sources are equal so we don't have to unzip images multiple times
            // sometimes this saves processing time, other times it leads to buggy behavior :/
            // really the only use case is saving time if a user flips back and forth between primary view selection and the previous page
            data = newData;

            // create an unbound instance and only bind elements when we know chunkTreeView.getRoot() != null
            SearchableTreeView searchableTreeView =
                SearchableTreeView.createUnboundInstance(chunkTreeView, imgSearchTxtField, regexMode);

            addTreeElems(searchableTreeView, data.getImageSetInfo());
            searchableTreeView.bind();

            if (data.getViewSelection() == null)
            {
                searchableTreeView.getTreeView().getSelectionModel().select(1);
                setImageRotation(0);
            }
            else
            {
                setDefaultSelection(searchableTreeView);
                setImageRotation(canRotateView() ? data.getViewRotation() : 0);
            }
        }
        else
        {
            // Just update the reference but don't refresh.
            data = newData;
        }
    }

    private void setDefaultSelection(@NotNull SearchableTreeView searchableTreeView)
    {
        // Set the initial selection to what is currently being used
        TreeItem<String> selectionItem = NONE_ITEM;
        String viewName = validateData().getViewSelection();
        if (viewName != null)
        {
            selectionItem = IntStream.range(0, searchableTreeView.getTreeView().getExpandedItemCount())
                .mapToObj(searchableTreeView.getTreeView()::getTreeItem)
                .filter(item -> Objects.equals(item.getValue(), viewName))
                .findFirst()
                .orElse(NONE_ITEM);
        }

        searchableTreeView.getTreeView().getSelectionModel().select(selectionItem);
    }

    private void addTreeElems(@NotNull SearchableTreeView searchableTreeView, @NotNull ImageSetInfo imageSetInfo)
    {
        TreeItem<String> rootItem = new TreeItem<>(imageSetInfo.getName());
        searchableTreeView.getTreeView().setRoot(rootItem);

        List<ImageIdentifier> primaryViewCandidates = imageSetInfo.getViews();

        if (canSelectNullView())
        {
            rootItem.getChildren().add(NONE_ITEM);
        }

        for (ImageIdentifier primaryViewCandidate : primaryViewCandidates)
        {
            //get parent of camera
            //if parent of camera is a group, create a group node and put it under the root, then add camera to it
            //unless that group already exists, then add the camera to the already created group

            TreeItem<String> destinationItem; //stores the node which the image will be added to
            if (primaryViewCandidate.group != null)
            {
                List<TreeItem<String>> rootChildren = rootItem.getChildren();
                AtomicBoolean groupAlreadyCreated = new AtomicBoolean(false);
                AtomicReference<TreeItem<String>> matchingItem = new AtomicReference<>();

                rootChildren.forEach(item ->
                {
                    if (item.getValue().equals(primaryViewCandidate.group))
                    {
                        groupAlreadyCreated.set(true);
                        matchingItem.set(item);
                    }
                });

                if (groupAlreadyCreated.get())
                {
                    //add camera to existing group
                    destinationItem = matchingItem.get();
                }
                else
                {//group has not been created yet
                    TreeItem<String> newGroup = new TreeItem<>(primaryViewCandidate.group);
                    rootItem.getChildren().add(newGroup);
                    destinationItem = newGroup;
                }
            }
            else
            {
                //parent is camera, so add image to root node
                //(camera is not part of a group)
                destinationItem = rootItem;
            }

            //set image and thumbnail
            TreeItem<String> imageTreeItem = createTreeItem(imageSetInfo.getThumbnailMap(), primaryViewCandidate);
            destinationItem.getChildren().add(imageTreeItem);
        }

        //unroll treeview
        searchableTreeView.getTreeView().getRoot().setExpanded(true);
    }

    private static @NotNull TreeItem<String> createTreeItem(@NotNull Map<Integer, Image> thumbnailImgMap, @NotNull ImageIdentifier primaryViewCandidate)
    {
        ImageView thumbnailImgView;
        Image img = thumbnailImgMap.get(primaryViewCandidate.id);
        thumbnailImgView = new ImageView(Objects.requireNonNullElseGet(img, // null if thumbnail not found in thumbnailImgMap
            () -> new Image(new File("question-mark.png").toURI().toString())));
        thumbnailImgView.setFitWidth(THUMBNAIL_SIZE);
        thumbnailImgView.setFitHeight(THUMBNAIL_SIZE);

        return new TreeItem<>(primaryViewCandidate.name, thumbnailImgView);
    }

    @FXML
    public final void selectImageInTreeView()
    {
        // selectedItem holds the cameraID associated with the image
        TreeItem<String> selectedItem = chunkTreeView.getSelectionModel().getSelectedItem();
        if (selectedItem == null)
        {
            return;
        }
        if (selectedItem.equals(chunkTreeView.getRoot()))
        {
            selectedItem.setExpanded(true);
            return;
        }

        if (!selectedItem.isLeaf())
        {
            selectedItem.setExpanded(!selectedItem.isExpanded());
            return;
        }

        if (selectedItem.getValue() != null)
        {
            loadManager.cancelLoad();

            if (selectedItem.equals(NONE_ITEM))
            {
                // Hide orientation controls
                orientationControls.setVisible(false);

                String advanceLabelOverride = validateData().getAdvanceLabelOverride();
                if (advanceLabelOverride != null)
                {
                    // Set confirm button text
                    setAdvanceLabelOverride(advanceLabelOverride);
                }

                imgViewText.setText("Keep model orientation as imported.");

                // Remove any image currently in the thumbnail viewer
                primaryImgView.setImage(null);
            }
            else
            {
                // Show orientation controls
                orientationControls.setVisible(canRotateView());

                // Set confirm button text
                setAdvanceLabelOverride(null);

                String imageName = selectedItem.getValue();
                imgViewText.setText(String.format("%s (preview)", imageName));

                // Set thumbnail as main image, then update to full resolution later
                // Don't set thumbnail if img is cached, otherwise would cause a flash
                if (!cache.contains(imageName))
                {
                    setThumbnailAsFullImage(selectedItem);
                }

                // Try to load the full resolution image.
                loadManager.loadImage(imageName);
            }
        }
    }

    private void setThumbnailAsFullImage(@NotNull TreeItem<String> selectedItem)
    {
        // Use thumbnail as main image if image is not found, or if larger resolution image is being loaded
        ImageView imageView = (ImageView) selectedItem.getGraphic();
        primaryImgView.setImage(imageView.getImage());
    }

    @FXML
    private void rotateRight()
    {
        //rotate in 90 degree increments
        primaryImgView.setRotate((primaryImgView.getRotate() + 90) % 360);
    }

    @FXML
    private void rotateLeft()
    {
        //rotate in 90 degree increments
        primaryImgView.setRotate((primaryImgView.getRotate() - 90) % 360);
    }

    private void setImageRotation(double rotation)
    {
        primaryImgView.setRotate(rotation % 360);
    }

    protected final @Nullable String getSelectedViewName()
    {
        return selectedViewNameProperty().get();
    }

    protected final @NotNull StringExpression selectedViewNameProperty()
    {
        return selectedViewName;
    }

    protected final @Nullable ViewSelectable getData()
    {
        return data;
    }

    @Override
    public final void receiveData(@Nullable ViewSelectable dataReceived)
    {
        newData = dataReceived;
    }
}
