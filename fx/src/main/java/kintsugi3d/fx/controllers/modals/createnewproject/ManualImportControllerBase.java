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

import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Paint;
import javafx.scene.text.Text;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import kintsugi3d.builder.io.RecentProjects;
import kintsugi3d.fx.controllers.modals.createnewproject.inputsources.ManualInputSource;
import kintsugi3d.fx.controllers.modals.createnewproject.inputsources.ValidatedInputSource;
import kintsugi3d.fx.controllers.paged.DataSourcePageControllerBase;
import kintsugi3d.fx.core.FrontendIO;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.List;

class ManualImportControllerBase extends DataSourcePageControllerBase<ValidatedInputSource>
{
    private final FileChooser camFileChooser = new FileChooser();
    private final FileChooser objFileChooser = new FileChooser();
    private final DirectoryChooser photoDirectoryChooser = new DirectoryChooser();
    @FXML private Text loadCheckCameras;
    @FXML private Text loadCheckObj;
    @FXML private Text loadCheckImages;
    @FXML private VBox root;
    @FXML private Label camPositionsTxt;
    @FXML private CheckBox undistortImagesCheckBox;
    private File cameraFile;
    private File meshFile;
    private File photosDir;

    @Override
    public final Region getRootNode()
    {
        return root;
    }

    @Override
    public final void initPage()
    {
        File recentFile = RecentProjects.getInstance().getMostRecentDirectory();
        setInitDirectories(recentFile);

        objFileChooser.setTitle("Select 3D model file");
        objFileChooser.getExtensionFilters().add(new ExtensionFilter("Wavefront OBJ file", "*.obj"));
        objFileChooser.getExtensionFilters().add(new ExtensionFilter("Stanford PLY file", "*.ply"));

        camFileChooser.setTitle("Select camera positions file");
        StringBuilder cameraPositionsTextBuilder = new StringBuilder("Camera Positions\n(");
        for (ExtensionFilter filter : getCameraExtensionFilters())
        {
            camFileChooser.getExtensionFilters().add(filter);
            cameraPositionsTextBuilder.append(filter.getDescription()).append(" or\n");
        }

        int finalIdx = cameraPositionsTextBuilder.length();
        cameraPositionsTextBuilder.replace(finalIdx - 4, finalIdx, ")");
        camPositionsTxt.setText(cameraPositionsTextBuilder.toString());

        photoDirectoryChooser.setTitle("Select source photo directory");

        setCanConfirm(true);
    }

    @SuppressWarnings("DesignForExtension")
    protected @NotNull List<ExtensionFilter> getCameraExtensionFilters()
    {
        return List.of(new ExtensionFilter("Agisoft Metashape XML file", "*.xml"),
            new ExtensionFilter("Reality Capture CSV file", "*.csv"));
    }

    @Override
    public final void refresh()
    {
        File recentFile = RecentProjects.getInstance().getMostRecentDirectory();
        setInitDirectories(recentFile);
    }

    @FXML
    private void camFileSelect()
    {
        File file = camFileChooser.showOpenDialog(getPageFrameController().getWindow());

        if (file != null)
        {
            cameraFile = file;
            setHomeDir(file);
            loadCheckCameras.setText("Loaded");
            loadCheckCameras.setFill(Paint.valueOf("LimeGreen"));
        }

        if (areAllFilesLoaded())
        {
            setCanAdvance(true);
        }
    }

    @FXML
    private void objFileSelect()
    {
        File file = objFileChooser.showOpenDialog(getPageFrameController().getWindow());

        if (file != null)
        {
            meshFile = file;
            setHomeDir(file);
            loadCheckObj.setText("Loaded");
            loadCheckObj.setFill(Paint.valueOf("LimeGreen"));
        }

        if (areAllFilesLoaded())
        {
            setCanAdvance(true);
        }
    }

    @FXML
    private void photoDirectorySelect()
    {
        File file = photoDirectoryChooser.showDialog(getPageFrameController().getWindow());

        if (file != null)
        {
            photosDir = file;
            setHomeDir(file);
            loadCheckImages.setText("Loaded");
            loadCheckImages.setFill(Paint.valueOf("LimeGreen"));
        }

        if (areAllFilesLoaded())
        {
            setCanAdvance(true);
        }
    }

    private boolean areAllFilesLoaded()
    {
        return cameraFile != null && meshFile != null && photosDir != null;
    }

    private void setHomeDir(@NotNull File home)
    {
        File parentDir = home.getParentFile();
        setInitDirectories(parentDir);
    }

    private void setInitDirectories(File file)
    {
        camFileChooser.setInitialDirectory(file);
        objFileChooser.setInitialDirectory(file);
        photoDirectoryChooser.setInitialDirectory(file);

        RecentProjects.getInstance().setMostRecentDirectory(file);
    }

    @SuppressWarnings("DesignForExtension")
    protected @NotNull ManualInputSource getData()
    {
        return new ManualInputSource(() -> FrontendIO.getInstance().showSaveProjectDialog(getPageFrameController().getWindow()))
            .setCameraFile(cameraFile)
            .setMeshFile(meshFile)
            .setNeedsUndistort(undistortImagesCheckBox.isSelected())
            .overrideFullResImageDirectory(photosDir);
    }

    @Override
    public final boolean tryAdvance()
    {
        return getData().tryValidate(getPage()::setOutData, getRootNode().getScene().getWindow());
    }

    @Override
    public final boolean tryConfirm()
    {
        ValidatedInputSource outData = getPage().getOutData();
        return outData != null && outData.confirm();
    }
}
