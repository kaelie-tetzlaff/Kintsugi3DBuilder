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

package kintsugi3d.fx.controllers.scene.lights;

import javafx.beans.InvalidationListener;
import javafx.beans.property.Property;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.value.ObservableValue;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.control.TableView.TableViewSelectionModel;
import javafx.scene.layout.VBox;
import kintsugi3d.builder.rendering.SceneViewport;
import kintsugi3d.fx.internal.ObservableLightingEnvironmentModel;
import kintsugi3d.fx.internal.ObservableProjectModel;
import kintsugi3d.fx.util.StaticUtilities;
import kintsugi3d.gl.vecmath.Vector2;
import kintsugi3d.gl.vecmath.Vector3;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.Collections;
import java.util.List;
import java.util.ResourceBundle;
import java.util.function.Predicate;

public class RootLightSceneController implements Initializable
{
    private static final Logger LOG = LoggerFactory.getLogger(RootLightSceneController.class);
    @FXML private VBox settings;
    @FXML private SettingsLightSceneController settingsController;
    @FXML private TableView<ObservableLightGroupSettings> tableView;
    @FXML private VBox groupControls;
    @FXML private VBox lightControls;
    @FXML private Button renameButton;

    private final Property<ObservableLightSettings> selectedLight = new SimpleObjectProperty<>();
    private int lastSelectedIndex = -1;

    private ObservableProjectModel projectModel;
    private SceneViewport sceneViewport;

    @SuppressWarnings("rawtypes")
    @Override
    public final void initialize(URL location, ResourceBundle resources)
    {
        //columns
        TableColumn<ObservableLightGroupSettings, String> nameCol = new TableColumn<>("Name");
        nameCol.setCellValueFactory(param ->
        {
            if (param.getValue().isLocked())
            {
                return new SimpleStringProperty(String.format("(L) %s", param.getValue().getName()));
            }
            else
            {
                return new SimpleStringProperty( param.getValue().getName());
            }
        });
        nameCol.setPrefWidth(90);
        tableView.getColumns().add(nameCol);

        for (int i = 0; i < ObservableLightGroupSettings.LIGHT_LIMIT; i++)
        {
            int currentIndex = i;
            TableColumn<ObservableLightGroupSettings, ObservableLightSettings> newCol = new TableColumn<>(String.valueOf(currentIndex + 1));
            newCol.setCellValueFactory(param -> param.getValue().lightListProperty().valueAt(currentIndex));
            newCol.setPrefWidth(20);
            tableView.getColumns().add(newCol);
        }

        tableView.getSelectionModel().setCellSelectionEnabled(true);

        //light selection listener
        //noinspection rawtypes
        tableView.getSelectionModel().getSelectedCells().addListener((ListChangeListener<TablePosition>) change ->
        {
            ObservableList<TablePosition> selectedCells = tableView.getSelectionModel().getSelectedCells();

            if (!selectedCells.isEmpty())
            {
                //new cell selected
                assert change.next() && change.getAddedSize() == 1;
                TablePosition<?, ?> tablePosition = tableView.getSelectionModel().getSelectedCells().get(0);
                ObservableValue<?> selectedCell = tablePosition.getTableColumn().getCellObservableValue(tablePosition.getRow());
                ObservableLightGroupSettings selectedLightGroup = getSelectedLightGroup();

                if (selectedCell != null && selectedCell.getValue() instanceof ObservableLightSettings)
                {
                    selectedLight.setValue((ObservableLightSettings) selectedCell.getValue());
                    lastSelectedIndex = tablePosition.getColumn() - 1;
                    if (selectedLightGroup != null)
                    {
                        selectedLightGroup.setSelectedLightIndex(lastSelectedIndex);
                    }

                }
                else
                {
                    selectedLight.setValue(null);
                    lastSelectedIndex = -1;
                    if (selectedLightGroup != null)
                    {
                        selectedLightGroup.setSelectedLightIndex(-1);
                    }
                }
            }
        });

        //preventing reordering or rearranging
        tableView.skinProperty().addListener((obs, oldS, newS) ->
        {
//            TableHeaderRow tableHeaderRow = (TableHeaderRow) tableView.lookup("TableHeaderRow");
//            tableHeaderRow.reorderingProperty().addListener((p, o, n) ->
//                tableHeaderRow.setReordering(false));
        });

        tableView.setSortPolicy(param -> false);
        tableView.setColumnResizePolicy(param -> false);

        selectedLight.addListener(settingsController.getChangeListener());
    }

    private @NotNull InvalidationListener generateLightChangeListener(@NotNull ObservableLightGroupSettings lightGroup)
    {
        return observable ->
        {
            TableViewSelectionModel<ObservableLightGroupSettings> selectionModel = tableView.getSelectionModel();
            int groupIndex = tableView.getItems().indexOf(lightGroup);
            TableColumn<ObservableLightGroupSettings, ?> selectedColumn = tableView.getColumns().get(lightGroup.getSelectedLightIndex() + 1);
            if (selectionModel.getSelectedIndex() == groupIndex && !selectionModel.isSelected(groupIndex, selectedColumn))
            {
                selectionModel.clearAndSelect(groupIndex, selectedColumn);
            }
        };
    }

    public final void injectDependencies(@NotNull ObservableLightingEnvironmentModel lightingModel,
                                         ObservableProjectModel injectedProjectModel, SceneViewport injectedSceneViewport)
    {
        projectModel = injectedProjectModel;
        sceneViewport = injectedSceneViewport;

        ObservableList<ObservableLightGroupSettings> lightGroupList = projectModel.getLightGroupList();
        tableView.setItems(lightGroupList);

        //lightGroupList.add(new LightGroupSetting("Free Lights"));

        lightGroupList.addListener((ListChangeListener<? super ObservableLightGroupSettings>) change ->
        {
            change.next();
            if (change.wasAdded() && change.getAddedSize() == lightGroupList.size())
            {
                tableView.getSelectionModel().select(0);
            }
        });

        for (ObservableLightGroupSettings lightGroup : lightGroupList)
        {
            lightGroup.selectedLightIndexProperty().addListener(generateLightChangeListener(lightGroup));
        }

        lightGroupList.addListener((ListChangeListener<? super ObservableLightGroupSettings>) change ->
        {
            while(change.next())
            {
                for (ObservableLightGroupSettings newLightGroup : change.getAddedSubList())
                {
                    newLightGroup.selectedLightIndexProperty().addListener(generateLightChangeListener(newLightGroup));
                }
            }
        });

        ObservableValue<ObservableLightGroupSettings> observableValue = tableView.getSelectionModel().selectedItemProperty();
        lightingModel.setSelectedLightGroupSetting(observableValue );

        // Select an initial light group / light source.
        selectLastLightGroup();
        selectLastLight();
    }

    @FXML
    private void newGroup()
    {
        //for now we will create a blank group
        //in the future we may want to duplicate the previous group instead
        projectModel.getLightGroupList().add(new ObservableLightGroupSettings());
        selectLastLightGroup();
    }

    private void selectLastLightGroup()
    {
        int newRowIndex = projectModel.getLightGroupList().size() - 1;
        tableView.getSelectionModel().clearAndSelect(newRowIndex, tableView.getColumns().get(0));
    }

    @FXML
    private void saveGroup()
    {
        LOG.debug("TODO saveGroup");//TODO
    }

    @FXML
    private void renameGroup()
    {
        EventHandler<ActionEvent> oldOnAction = renameButton.getOnAction();//backup the old on action event for the rename button

        //disable all
        groupControls.getChildren().iterator().forEachRemaining(node -> node.setDisable(true));
        lightControls.getChildren().iterator().forEachRemaining(node -> node.setDisable(true));

        settings.setDisable(true);
        renameButton.setDisable(false);

        int renameIndex = groupControls.getChildren().indexOf(renameButton);

        TextField renameTextField = new TextField();
        groupControls.getChildren().add(renameIndex + 1, renameTextField);

        Button cancelRenameButton = new Button("Cancel");
        groupControls.getChildren().add(renameIndex + 2, cancelRenameButton);

        renameTextField.setMaxWidth(Double.MAX_VALUE);
        cancelRenameButton.setMaxWidth(Double.MAX_VALUE);

        //set up to event handlers, one to return the controls back to their original state,
        //and the other to actually perform the rename
        EventHandler<ActionEvent> finishRename = event ->
        {
            groupControls.getChildren().removeAll(renameTextField, cancelRenameButton);
            renameButton.setOnAction(oldOnAction);

            groupControls.getChildren().iterator().forEachRemaining(n -> n.setDisable(false));
            lightControls.getChildren().iterator().forEachRemaining(n -> n.setDisable(false));

            settings.setDisable(false);
            tableView.refresh();
        };

        EventHandler<ActionEvent> doRename = event ->
        {
            String newName = renameTextField.getText();
            if (!newName.isEmpty())
            {
                tableView.getSelectionModel().getSelectedItem().setName(newName);
            }

            finishRename.handle(event);
        };

        //set the on actions
        renameButton.setOnAction(doRename);
        cancelRenameButton.setOnAction(finishRename);
        renameTextField.setOnAction(doRename);

        renameTextField.setText(tableView.getSelectionModel().getSelectedItem().getName());
        renameTextField.requestFocus();
        renameTextField.selectAll();
    }

    @FXML
    private void moveUPGroup()
    {
        if (getSelectedLightGroupIndex() > 0)
        {
            Collections.swap(projectModel.getLightGroupList(), getSelectedLightGroupIndex(), getSelectedLightGroupIndex() - 1);
        }
    }

    @FXML
    private void moveDOWNGroup()
    {
        List<ObservableLightGroupSettings> lightGroupList = projectModel.getLightGroupList();
        if (getSelectedLightGroupIndex() < lightGroupList.size() - 1)
        {
            Collections.swap(lightGroupList, getSelectedLightGroupIndex(), getSelectedLightGroupIndex() + 1);
        }
    }

    @FXML
    private void lockGroup()
    {
        if (getSelectedLightGroup() != null)
        {
            boolean n = !getSelectedLightGroup().isLocked();
            getSelectedLightGroup().setLocked(n);
            if (selectedLight.getValue() != null)
            {
                settingsController.setDisabled(n || selectedLight.getValue().locked().get());
            }
        }

        tableView.refresh();
    }

    @FXML
    private void keyframeGroup()
    {
        LOG.debug("TODO keyframeGroup");//TODO
    }

    @FXML
    private void deleteGroup()
    {
        List<ObservableLightGroupSettings> lightGroupList = projectModel.getLightGroupList();
        int selectedRow = getSelectedLightGroupIndex();

        if (lightGroupList.size() > selectedRow && selectedRow >= 0)
        {
            Dialog<ButtonType> confirmation = StaticUtilities.createConfirmDialog("This action cannot be reversed.");
            confirmation.setHeaderText(String.format("Are you sure you want to delete the following light group: %s?",
                lightGroupList.get(selectedRow).getName()));
            confirmation.setTitle("Delete?");

            confirmation.showAndWait()
                .filter(Predicate.isEqual(ButtonType.OK))
                .ifPresent(response -> lightGroupList.remove(selectedRow));
        }
    }

    @FXML
    private void newLight()
    {
        ObservableLightGroupSettings selectedLightGroup = getSelectedLightGroup();
        if (selectedLightGroup != null)
        {
            if (lastSelectedIndex >= 0 && lastSelectedIndex < selectedLightGroup.getLightCount())
            {
                ObservableLightSettings lastSelectedLight = selectedLightGroup.lightListProperty().get(lastSelectedIndex);
                Vector3 currentLightTarget =
                    new Vector3((float) lastSelectedLight.targetX().get(), (float) lastSelectedLight.targetY().get(), (float) lastSelectedLight.targetZ().get());
                Vector2 windowPosition = sceneViewport.projectPoint(currentLightTarget);

                Vector2 newWindowPosition;

                if (windowPosition.x > 0.5f)
                {
                    newWindowPosition = windowPosition.minus(new Vector2(0.15625f, 0));
                }
                else
                {
                    newWindowPosition = windowPosition.plus(new Vector2(0.125f, 0));
                }

                Vector3 objectLightTarget = sceneViewport.get3DPositionAtCoordinates(newWindowPosition.x, newWindowPosition.y);

                Vector3 cameraCenter = sceneViewport.getViewportCenter();
                float currentDistance = cameraCenter.distance(currentLightTarget);
                Vector3 equidistantLightTarget = cameraCenter
                    .plus(sceneViewport.getViewingDirection(newWindowPosition.x, newWindowPosition.y).times(currentDistance));

                if (objectLightTarget != null && cameraCenter.distance(objectLightTarget) < currentDistance)
                {
                    selectedLightGroup.addLight(lastSelectedIndex, objectLightTarget.x, objectLightTarget.y, objectLightTarget.z);
                }
                else
                {
                    selectedLightGroup.addLight(lastSelectedIndex, equidistantLightTarget.x, equidistantLightTarget.y, equidistantLightTarget.z);
                }
            }
            else
            {
                selectedLightGroup.addLight();
            }

            selectLastLight();
        }
    }

    private void selectLastLight()
    {
        tableView.refresh();

        int lightCount = getSelectedLightGroup().getLightCount();
        if (lightCount > 0)
        {
            tableView.getSelectionModel().clearAndSelect(tableView.getSelectionModel().getSelectedIndex(),
                tableView.getColumns().get(lightCount));
        }
    }

    @FXML
    private void saveLight()
    {
        LOG.debug("TODO saveLight");//TODO
    }

    @FXML
    private void lockLight()
    {
        if (selectedLight.getValue() != null)
        {
            boolean newValue = !selectedLight.getValue().locked().get();
            selectedLight.getValue().locked().set(newValue);
            settingsController.setDisabled(newValue || selectedLight.getValue().isGroupLocked());
            if (newValue)
            {
                selectedLight.getValue().name().set("L");
            }
            else
            {
                selectedLight.getValue().name().set("X");
            }
            tableView.refresh();
        }
    }

    @FXML
    private void deleteLight()
    {
        ObservableLightGroupSettings selectedLightGroup = getSelectedLightGroup();
        if (selectedLightGroup != null && lastSelectedIndex >= 0 && lastSelectedIndex < selectedLightGroup.getLightCount())
        {
            Dialog<ButtonType> confirmation = StaticUtilities.createConfirmDialog("This action cannot be reversed.");
            confirmation.setHeaderText(String.format("Are you sure you want to delete light %d from the following group: %s?",
                lastSelectedIndex + 1, selectedLightGroup.getName()));
            confirmation.setTitle("Delete?");

            confirmation.showAndWait()
                .filter(Predicate.isEqual(ButtonType.OK))
                .ifPresent(response ->
                {
                    selectedLightGroup.removeLight(lastSelectedIndex);
                    tableView.refresh();
                    tableView.getSelectionModel().selectPrevious();
                });
        }
    }

    private int getSelectedLightGroupIndex()
    {
        return tableView.getSelectionModel().getSelectedIndex();
    }

    private ObservableLightGroupSettings getSelectedLightGroup()
    {
        return tableView.getSelectionModel().getSelectedItem();
    }
}
