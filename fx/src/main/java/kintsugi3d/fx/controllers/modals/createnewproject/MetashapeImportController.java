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

package kintsugi3d.fx.controllers.modals.createnewproject;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Paint;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import javafx.stage.Stage;
import kintsugi3d.builder.io.RecentProjects;
import kintsugi3d.builder.io.metashape.MetashapeChunk;
import kintsugi3d.builder.io.metashape.MetashapeDocument;
import kintsugi3d.builder.io.metashape.MetashapeModel;
import kintsugi3d.fx.controllers.modals.createnewproject.inputsources.MetashapeProjectInputSource;
import kintsugi3d.fx.controllers.modals.createnewproject.inputsources.NonValidatedInputSource;
import kintsugi3d.fx.controllers.paged.DataSourcePageControllerBase;
import kintsugi3d.fx.core.FrontendIO;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.List;
import java.util.Objects;

public class MetashapeImportController extends DataSourcePageControllerBase<NonValidatedInputSource>
{
    @FXML private Label fileNameTxtField;
    @FXML private Pane rootPane;
    @FXML private Text loadMetashapeObject;

    @FXML private ChoiceBox<String> chunkSelectionChoiceBox;
    @FXML private ChoiceBox<String> modelSelectionChoiceBox;

    private MetashapeDocument metashapeDocument;

    private static final String NO_MODEL_ID_MSG = "No Model ID";
    private static final String NO_MODEL_NAME_MSG = "Unnamed Model";
    private static final String SPACER = "   ";

    @FXML private FileChooser psxFileChooser;

    @Override
    public final Region getRootNode()
    {
        return rootPane;
    }

    @Override
    public final void initPage()
    {
        psxFileChooser = new FileChooser();
        psxFileChooser.setTitle("Choose .psx file");
        psxFileChooser.getExtensionFilters().add(new ExtensionFilter("Metashape files (*.psx)", "*.psx"));
        psxFileChooser.setInitialDirectory(RecentProjects.getInstance().getMostRecentDirectory());

        setCanConfirm(true);
    }

    @Override
    public final void refresh()
    {
        updateLoadedIndicators();
        //need to do Platform.runLater so updateModelSelectionChoiceBox can pull info from chunkSelectionChoiceBox
        chunkSelectionChoiceBox.setOnAction(event -> Platform.runLater(() ->
        {
            metashapeDocument.selectChunk(chunkSelectionChoiceBox.getValue());
            updateModelSelectionChoiceBox();
            updateLoadedIndicators();
        }));

        modelSelectionChoiceBox.setOnAction(event ->
        {
            String selection = modelSelectionChoiceBox.getValue();

            String name = getModelNameFromSelection(selection);
            String id = getModelIDFromSelection(selection);
            Integer optId = id != null ? Integer.parseInt(id) : null;

            MetashapeChunk selectedChunk = metashapeDocument.getSelectedChunk();
            if (selectedChunk != null)
            {
                for (MetashapeModel model : selectedChunk.getModels())
                {
                    if (name.equals(model.getLabel()) &&
                        Objects.equals(optId, model.getId()))
                    {
                        selectedChunk.selectModel(model);
                    }
                }
            }
        });

        psxFileChooser.setInitialDirectory(RecentProjects.getInstance().getMostRecentDirectory());
    }

    @Override
    public final boolean tryAdvance()
    {
        MetashapeProjectInputSource inputSource = new MetashapeProjectInputSource(
            () -> FrontendIO.getInstance().showSaveProjectDialog(getPageFrameController().getWindow()));

        MetashapeChunk selectedChunk = metashapeDocument.getSelectedChunk();
        if (selectedChunk != null)
        {
            inputSource.setMetashapeModel(selectedChunk.getSelectedModel());
        }

        getPage().setOutData(inputSource);

        return true;
    }

    private static @Nullable String getModelIDFromSelection(@Nullable String selectionAsString)
    {
        //TODO: need to revisit this when formatting of model selection choice box changes
        if (selectionAsString == null || selectionAsString.startsWith(NO_MODEL_ID_MSG))
        {
            return null;
        }

        return selectionAsString.substring(0, selectionAsString.indexOf(' '));
    }

    private static @NotNull String getModelNameFromSelection(@Nullable String selectionAsString)
    {
        //TODO: need to revisit this when formatting of model selection choice box changes
        if (selectionAsString == null || selectionAsString.endsWith(NO_MODEL_NAME_MSG))
        {
            return "";
        }
        else
        {
            return selectionAsString.substring(selectionAsString.indexOf(' ') + SPACER.length());
        }
    }

    @FXML
    private void psxFileSelect(@NotNull ActionEvent actionEvent)
    {
        Stage stage = (Stage) ((Node) actionEvent.getSource()).getScene().getWindow();
        File file = psxFileChooser.showOpenDialog(stage);

        if (file != null)
        {
            RecentProjects.getInstance().setMostRecentDirectory(file.getParentFile());
            psxFileChooser.setInitialDirectory(RecentProjects.getInstance().getMostRecentDirectory());

            fileNameTxtField.setText(file.getName());
            updateChoiceBoxes(file);
        }
    }

    private void updateChoiceBoxes(@NotNull File psxFile)
    {
        loadMetashapeDocument(psxFile);
        updateModelSelectionChoiceBox();
        updateLoadedIndicators();
    }

    private void updateModelSelectionChoiceBox()
    {
        modelSelectionChoiceBox.getItems().clear();
        modelSelectionChoiceBox.setDisable(true);

        if (chunkSelectionChoiceBox.getItems().isEmpty())
        {
            return;
        }

        MetashapeChunk selectedChunk = metashapeDocument.getSelectedChunk();
        if (selectedChunk != null)
        {
            for (MetashapeModel model : selectedChunk.getModels())
            {
                String modelID = model.getId() != null ? String.valueOf(model.getId()) : NO_MODEL_ID_MSG;
                String label = model.getLabel();
                String modelName = label == null || label.isBlank() ? NO_MODEL_NAME_MSG : label;
                modelSelectionChoiceBox.getItems().add(String.format("%s%s%s", modelID, SPACER, modelName));
            }

            if (hasModels())
            {
                //initialize choice box to first option instead of null option
                //then set to default model if the chunk has one
                modelSelectionChoiceBox.setValue(modelSelectionChoiceBox.getItems().get(0));
                modelSelectionChoiceBox.setDisable(false);

                Integer defaultModelID = selectedChunk.getDefaultModelID();
                if (defaultModelID != null)
                {
                    modelSelectionChoiceBox.getItems().stream()
                        .filter(obj ->
                        {
                            String modelID = getModelIDFromSelection(obj);
                            if (modelID != null)
                            {
                                int id = Integer.parseInt(modelID);
                                return defaultModelID.equals(id);
                            }
                            else
                            {
                                return false;
                            }
                        })
                        .findFirst()
                        .ifPresent(modelSelectionChoiceBox::setValue);
                }
            }
            else
            {
                error("Metashape chunk has no models.", "Please select another chunk or import manually.");
            }
        }
        else
        {
            error("No Metashape chunk selected.", "Please select a chunk or import manually.");
        }
    }

    private boolean hasModels()
    {
        if (metashapeDocument != null)
        {
            MetashapeChunk selectedChunk = metashapeDocument.getSelectedChunk();
            return selectedChunk != null && !selectedChunk.getModels().isEmpty();
        }
        else
        {
            return false;
        }
    }

    private void loadMetashapeDocument(@NotNull File psxFile)
    {
        chunkSelectionChoiceBox.setDisable(true);

        //load chunks into chunk selection module
        metashapeDocument = new MetashapeDocument(psxFile.getPath());

        List<MetashapeChunk> chunks = metashapeDocument.tryGetChunks();

        if (chunks != null)
        {
            chunkSelectionChoiceBox.getItems().clear();

            boolean missingChunks = false;
            for (MetashapeChunk chunk : chunks)
            {
                if (chunk.hasModels())
                {
                    chunkSelectionChoiceBox.getItems().add(chunk.getLabel());
                }
                else
                {
                    missingChunks = true;
                }
            }

            boolean allMissingChunks = chunkSelectionChoiceBox.getItems().isEmpty();
            setCanAdvance(!allMissingChunks);

            if (allMissingChunks)
            {
                if (chunks.isEmpty())
                {
                    error("Metashape document has no chunks.",
                        "Metashape document has no chunks. Please select another project or import manually.");
                }
                else
                {
                    error("All chunks are missing models.",
                        "None of your chunks have valid model data. Please select another project or import manually.");
                }

                modelSelectionChoiceBox.getItems().clear();
            }
            else
            {
                setCanAdvance(true);
                if (missingChunks)
                {
                    warning("Some chunks are missing models.",
                        "Some of your chunks do not have models. They will not appear in the dropdown.");
                }

                //initialize choice box to first option instead of null option
                chunkSelectionChoiceBox.setValue(chunkSelectionChoiceBox.getItems().get(0));
                chunkSelectionChoiceBox.setDisable(false);

                //set chunk to default chunk if it has one
                int activeChunkID = metashapeDocument.getActiveChunkID();
                String chunkName = metashapeDocument.getChunkNameFromID(activeChunkID);
                if (chunkSelectionChoiceBox.getItems().contains(chunkName))
                {
                    chunkSelectionChoiceBox.setValue(chunkName);
                }
            }
        }
        else
        {
            error("Metashape chunks failed to load.",
                "Metashape chunks failed to load. Please select another project or import manually.");
        }
    }

    private void updateLoadedIndicators()
    {
        if (hasModels())
        {
            loadMetashapeObject.setText("Loaded");
            loadMetashapeObject.setFill(Paint.valueOf("LimeGreen"));
        }
        else
        {
            loadMetashapeObject.setText("Unloaded");
            loadMetashapeObject.setFill(Paint.valueOf("Red"));
        }
    }
}