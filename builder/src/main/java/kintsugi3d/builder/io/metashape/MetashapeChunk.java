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

package kintsugi3d.builder.io.metashape;

import javafx.scene.image.Image;
import kintsugi3d.builder.resources.project.MissingImagesException;
import kintsugi3d.builder.util.UnzipHelper;
import kintsugi3d.util.ImageFinder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.text.MessageFormat;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;


public final class MetashapeChunk
{
    private static final Logger LOG = LoggerFactory.getLogger(MetashapeChunk.class);

    private final @NotNull MetashapeDocument metashapeDocument;
    private final @Nullable String label;
    private int id;//TODO: is this optional?

    private @Nullable Document chunkXML;
    private @Nullable Document frameXML;

    private @NotNull List<MetashapeModel> models = new ArrayList<>(8);
    private @Nullable Integer defaultModelID;
    private @Nullable MetashapeModel currentModel;
    private @Nullable File thumbnailsDir;

    private @Nullable File masksDir;
    private @Nullable File masksDirOverride;

    private boolean masksEnabled;

    public static @NotNull MetashapeChunk parseFromElement(@NotNull MetashapeDocument document, @NotNull Element chunkElement) throws IOException
    {
        Integer chunkID = null;
        String tempChunkID = chunkElement.getAttribute("id");
        if (!tempChunkID.isBlank())
        {
            chunkID = Integer.parseInt(tempChunkID);
        }

        String chunkZipPath = chunkElement.getAttribute("path"); //gives xx/chunk.zip where xx is a number

        //append this path to the psxFilePath (without ".psx" at the end)
        chunkZipPath = new File(new File(document.getPSXPathBase() + ".files"), chunkZipPath).getPath();

        //fullChunkDocument has info about chunk name, cameras, images, etc.
        Document fullChunkDocument = UnzipHelper.unzipToDocument(new File(chunkZipPath));

        //get default model id if the chunk has one
        Integer defaultModelID = null;

        // TODO Figure out why NullPointException would be thrown, change to explicit null check,
        //  and remove inspection suppression.
        //noinspection ProhibitedExceptionCaught
        try
        {
            Element modelsElem = (Element) fullChunkDocument.getElementsByTagName("models").item(0);
            defaultModelID = Integer.parseInt(modelsElem.getAttribute("active_id"));
        }
        catch (NumberFormatException | NullPointerException e)
        {
            LOG.warn("Could not find active id for {}", document.getPsxFile(), e);
        }

        //only one chunk in this inner chunk document, so no need for a for loop
        Element fullChunkElement = (Element) fullChunkDocument.getElementsByTagName("chunk").item(0);

        String chunkName = fullChunkElement.getAttribute("label");
        if (chunkName.isBlank())
        {
            chunkName = null;
        }

        //unzip frame.zip, use frame 0 by default
        NodeList frames = fullChunkDocument.getElementsByTagName("frame");
        String frameZipPath = "";
        if (frames.getLength() > 0)
        {
            Element frameElem = (Element) frames.item(0);
            String subPath = frameElem.getAttribute("path");
            frameZipPath = new File(new File(chunkZipPath).getParent(), subPath).getAbsolutePath();
        }

        Document frameXML = null;
        try
        {
            frameXML = UnzipHelper.unzipToDocument(new File(frameZipPath));
        }
        catch (IOException e)
        {
            LOG.error("An error occurred loading frame.xml for Metashape chunk:", e);
        }

        MetashapeChunk returned = new MetashapeChunk(chunkName, document)
            .setChunkXML(fullChunkDocument)
            .setFrameXML(frameXML)
            .setChunkID(chunkID)
            .setDefaultModelID(defaultModelID);

        NodeList modelList = fullChunkDocument.getElementsByTagName("model");
        List<MetashapeModel> models = new ArrayList<>(modelList.getLength());

        if (frameXML != null)
        {
            //parse thumbnail info
            NodeList thumbnails = frameXML.getElementsByTagName("thumbnails");
            if (thumbnails.getLength() > 0)
            {
                Element thumbnailsElem = (Element) thumbnails.item(0);
                //thumbnails path is relative to frame.zip's parent directory
                File thumbnailsDir = new File(new File(frameZipPath).getParent(), thumbnailsElem.getAttribute("path"));
                if (thumbnailsDir.exists())
                {
                    returned.thumbnailsDir = thumbnailsDir;
                }
            }

            //parse mask info
            NodeList masks = frameXML.getElementsByTagName("masks");
            if (masks.getLength() > 0)
            {
                Element masksElem = (Element) masks.item(0);
                //masks path is relative to frame.zip's parent directory
                File masksDir = new File(new File(frameZipPath).getParent(), masksElem.getAttribute("path"));
                if (masksDir.exists())
                {
                    returned.masksDir = masksDir;
                }
            }

            //if model list is empty, then there is likely a single model listed in frameXml
            if (modelList.getLength() == 0)
            {
                NodeList modelNodeList = frameXML.getElementsByTagName("model");
                Element modelElem = (Element) modelNodeList.item(0);

                if (modelElem != null)
                {
                    MetashapeModel model = MetashapeModel.parseFromElement(returned, modelElem);
                    returned.currentModel = model;
                    models.add(model);
                }
            }
        }

        boolean defaultIdNotFound = true;
        for (int i = 0; i < modelList.getLength(); ++i)
        {
            Element elem = (Element) modelList.item(i);
            MetashapeModel model = MetashapeModel.parseFromElement(returned, elem);
            if (model.getID() != null && model.getID().equals(defaultModelID))
            {
                returned.currentModel = model;
                defaultIdNotFound = false;
            }
            models.add(model);
        }

        if (defaultIdNotFound && !models.isEmpty())
        {
            returned.currentModel = models.get(0);
        }

        returned.models = models;

        return returned;
    }

    public boolean hasModels()
    {
        return !models.isEmpty();
    }

    public void selectModel(MetashapeModel model)
    {
        currentModel = model;
    }

    private @NotNull MetashapeChunk setChunkID(@Nullable Integer chunkID)
    {
        id = Objects.requireNonNullElse(chunkID, -1);
        return this;
    }

    private @NotNull MetashapeChunk setDefaultModelID(@Nullable Integer defaultModelID)
    {
        this.defaultModelID = defaultModelID;
        return this;
    }

    private @NotNull MetashapeChunk setFrameXML(@Nullable Document frameXML)
    {
        this.frameXML = frameXML;
        return this;
    }

    private @NotNull MetashapeChunk setChunkXML(@NotNull Document doc)
    {
        chunkXML = doc;
        return this;
    }

    public @NotNull Document getFrameXML()
    {
        return Objects.requireNonNull(frameXML, "No frame XML has been specified.");
    }

    public @NotNull String getChunkDirectoryPath()
    {
        String psxFilePath = metashapeDocument.getPsxFile().getPath();
        String psxPathBase = psxFilePath.substring(0, psxFilePath.length() - 4); //remove ".psx" from path
        return new File(new File(psxPathBase + ".files"), Integer.toString(id)).getPath();
    }

    public @NotNull String getFrameDirectoryPath()
    {
        return new File(new File(getChunkDirectoryPath()), "0").getPath();
    }

    public @NotNull String getFramePath()
    {
        return new File(new File(getFrameDirectoryPath()), "frame.zip").getPath();
    }


    private MetashapeChunk(@Nullable String label, @NotNull MetashapeDocument parentDocument)
    {
        this.label = label;
        metashapeDocument = parentDocument;
    }

    public @NotNull Integer getID()
    {
        return id;
    }

    public @Nullable MetashapeModel getSelectedModel()
    {
        return currentModel;
    }

    public @NotNull MetashapeModel tryGetSelectedModel()
    {
        return Objects.requireNonNull(currentModel, "No model is selected.");
    }

    public @NotNull Map<Integer, Image> loadThumbnailImageList()
    {
        return thumbnailsDir == null ? Map.of() : UnzipHelper.unzipImagesToMap(thumbnailsDir);
    }

    private @NotNull List<Element> findChunkXMLCameras()
    {
        NodeList cams = Objects.requireNonNull(chunkXML, "Metashape chunk XML document has not been specified.")
            .getElementsByTagName("camera");
        return IntStream.range(0, cams.getLength())
            .mapToObj(cams::item)
            .filter(camera -> camera.getNodeType() == Node.ELEMENT_NODE)
            .map(camera -> (Element) camera)
            .collect(Collectors.toList());
    }

    public @NotNull List<Element> findEnabledCameras()
    {
        Collection<Element> cams = findChunkXMLCameras();
        List<Element> enabledCams = new ArrayList<>(cams.size());

        for (Element cam : cams)
        {
            String enabled = cam.getAttribute("enabled");

            if ("true".equals(enabled) ||
                "1".equals(enabled) ||
                enabled.isEmpty() /*cam is enabled by default*/)
            {
                enabledCams.add(cam);
            }
        }
        return enabledCams;
    }

    public @NotNull Map<Integer, String> buildCameraPathsMap(boolean useRelativePaths, @NotNull Collection<File> disabledImageFiles)
        throws FileNotFoundException, MissingImagesException
    {
        File rootDirectory = metashapeDocument.getPsxFile().getParentFile();
        if (!rootDirectory.exists())
        {
            throw new FileNotFoundException(MessageFormat.format("Root directory does not exist: {0}", rootDirectory));
        }

        Map<Integer, String> cameraPathsMap = new HashMap<>(128);

        // Open the xml files that contains all the cameras' ids and file paths
        if (frameXML == null || frameXML.getDocumentElement() == null)
        {
            throw new FileNotFoundException("No frame document found");
        }

        // Loop through the cameras and store each pair of id and path in the map
        NodeList cameraList = ((Element) frameXML.getElementsByTagName("frame").item(0))
            .getElementsByTagName("camera");

        List<File> missingFiles = new ArrayList<>(8);

        // full res image paths in frame.xml are relative to the frame document itself
        File defaultFullResSearchDirectory = new File(getFramePath()).getParentFile();

        // Override is used in place of defaultFullResSearchDirectory, if present.
        File fullResOverride = tryGetSelectedModel().getLoadPreferences().getFullResOverride();

        File exceptionFolder = null;

        for (int i = 0; i < cameraList.getLength(); i++)
        {
            Element cameraElement = (Element) cameraList.item(i);
            int cameraId = Integer.parseInt(cameraElement.getAttribute("camera_id"));

            // TODO: Doesn't work because frame.xml doesn't have enabled/disabled or sensor_id info
//            String enabled = cameraElement.getAttribute("enabled");
//            String sensorID = cameraElement.getAttribute("sensor_id");

//            if ((enabled.isEmpty() || "true".equals(enabled) || "1".equals(enabled)) && !sensorID.isEmpty()) // skip disabled or uncalibrated images
//            {

            String pathAttribute = ((Element) cameraElement.getElementsByTagName("photo").item(0)).getAttribute("path");

            // Resolve directory override if present and search for variant file extensions
            File imageFile;
            String path = null;
            if (fullResOverride != null)
            {
                String pathAttributeName = new File(pathAttribute).getName();
                imageFile = new File(fullResOverride, pathAttributeName);
                File foundImageFile = ImageFinder.tryFindImageFile(imageFile);
                if (foundImageFile != null)
                {
                    path = foundImageFile.getName();
                }
            }
            else
            {
                imageFile = new File(defaultFullResSearchDirectory, pathAttribute);
                File foundImageFile = ImageFinder.tryFindImageFile(imageFile);
                if (foundImageFile != null)
                {
                    path = rootDirectory.toPath().toAbsolutePath().relativize(foundImageFile.toPath().toAbsolutePath()).toString();
                }
            }

            if (!disabledImageFiles.contains(imageFile)) // Skip images that were previously disabled (i.e. ignored missing files)
            {
                if (path != null && !path.isBlank()) // If file exists: add to camera map
                {
                    // Add pair to the map
                    String finalPath = useRelativePaths ? path : imageFile.getAbsolutePath();
                    cameraPathsMap.put(cameraId, finalPath);
                }
                else // File does not exist: Add to list of missing files for when exception is thrown
                {
                    missingFiles.add(imageFile);
                    exceptionFolder = imageFile.getParentFile();
                }
            }
//            }
        }

        if (!missingFiles.isEmpty())
        {
            throw new MissingImagesException("Project is missing images.", missingFiles, exceptionFolder);
        }

        return cameraPathsMap;
    }

    public String getCurrentModelPath()
    {
        return tryGetSelectedModel().getPath();
    }

    public @NotNull List<MetashapeModel> getModels()
    {
        return Collections.unmodifiableList(models);
    }

    public @Nullable String getLabel()
    {
        return label;
    }

    /**
     * May be null.
     * @return
     */
    public @Nullable Integer getDefaultModelID()
    {
        return defaultModelID;
    }

    public int getCurrentModelID()
    {
        return Objects.requireNonNullElse(tryGetSelectedModel().getID(), -1);
    }

    public @NotNull File getPsxFile()
    {
        return metashapeDocument.getPsxFile();
    }

    public @NotNull MetashapeDocument getParentDocument()
    {
        return metashapeDocument;
    }

    public boolean hasImportedMasks()
    {
        return masksDir != null;
    }

    public @Nullable File getMasksDirectory()
    {
        if (masksEnabled)
        {
            return masksDirOverride == null ? masksDir : masksDirOverride;
        }
        else
        {
            return null;
        }
    }

    public void setMasksDirectoryOverride(@Nullable File dir)
    {
        masksDirOverride = dir;
    }

    public boolean areMasksEnabled()
    {
        return masksEnabled;
    }

    public void setMasksEnabled(boolean masksEnabled)
    {
        this.masksEnabled = masksEnabled;
    }


    @Override
    public boolean equals(Object obj)
    {
        if (!(obj instanceof MetashapeChunk))
        {
            return false;
        }

        MetashapeChunk other = (MetashapeChunk) obj;

        //chunk name is the same
        //psx path is the same
        //selected models are equal

        return Objects.equals(label, other.label) &&
            Objects.equals(metashapeDocument.getPsxFile(), other.metashapeDocument.getPsxFile());
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(label, metashapeDocument.getPsxFile());
    }
}
