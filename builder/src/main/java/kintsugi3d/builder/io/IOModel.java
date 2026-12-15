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

package kintsugi3d.builder.io;

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.ReadonlyViewSet;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.fit.settings.ExportSettings;
import kintsugi3d.builder.io.XMLHelper.ErrorLogger;
import kintsugi3d.builder.io.XMLHelper.ErrorsAsWarningsLogger;
import kintsugi3d.builder.io.events.*;
import kintsugi3d.builder.io.metashape.MetashapeModel;
import kintsugi3d.builder.io.metashape.MetashapeTextures;
import kintsugi3d.builder.rendering.ReadonlyImageBasedRenderable;
import kintsugi3d.builder.rendering.Rendering;
import kintsugi3d.builder.resources.project.cache.ImageCache;
import kintsugi3d.builder.resources.project.texture.TextureResources;
import kintsugi3d.builder.state.shader.ShaderInfo;
import kintsugi3d.builder.util.ApplicationFolders;
import kintsugi3d.builder.util.UnzipHelper;
import kintsugi3d.builder.util.events.EventDispatcher;
import kintsugi3d.builder.util.events.EventListeners;
import kintsugi3d.gl.core.Context;
import kintsugi3d.gl.geometry.ReadonlyVertexGeometry;
import kintsugi3d.gl.interactive.DefaultProgressMonitor;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import kintsugi3d.gl.material.ReadonlyImportedMaterial;
import kintsugi3d.gl.util.ImageHelper;
import kintsugi3d.gl.vecmath.Vector3;
import kintsugi3d.util.EncodableColorImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public class IOModel implements IO
{
    private static final Logger LOG = LoggerFactory.getLogger(IOModel.class);

    private static final String OPEN_PROJECT_ERROR_MESSAGE = "An error occurred opening project";
    private static final String VIEW_SET_LOADING_THREAD_NAME = "View Set Loading Thread";

    private volatile IOHandler handler;
    private final AggregateProgressMonitor progressMonitor = new AggregateProgressMonitor();
    private final CancellationMonitor cancellationMonitor = new CancellationMonitor();

    // Set defaults just in case the load options model is never set (i.e. testing)
    private ReadonlyLoadOptionsModel loadOptionsModel = new SimpleLoadOptionsModel();

    private @Nullable File currentProjectFile;
    private @Nullable File currentViewSetFile;

    private final EventDispatcher<ProjectOpenedListener, ProjectOpenedEvent> projectOpened
        = new EventDispatcher<>(ProjectOpenedListener::onProjectOpened);
    private final EventDispatcher<ProjectSavedListener, ProjectSavedEvent> projectSaved
        = new EventDispatcher<>(ProjectSavedListener::onProjectSaved);
    private final EventDispatcher<ProjectClosedListener, ProjectClosedEvent> projectClosed
        = new EventDispatcher<>(ProjectClosedListener::onProjectClosed);

    public IOModel()
    {
        progressMonitor.addSubMonitor(cancellationMonitor);
    }

    @Override
    public final void initialize(@SuppressWarnings("ParameterHidesMemberVariable") IOHandler handler)
    {
        if (this.handler == null)
        {
            this.handler = handler;
            this.handler.setProgressMonitor(progressMonitor);
        }
        else
        {
            throw new IllegalStateException("I/O has already been initialized.");
        }
    }

    @Override
    public final @NotNull ProgressMonitor getAggregateProgressMonitor()
    {
        return progressMonitor;
    }

    @Override
    public final void addProgressMonitor(@NotNull ProgressMonitor monitor)
    {
        progressMonitor.addSubMonitor(monitor);
    }

    @Override
    public final ReadonlyLoadOptionsModel getLoadOptionsModel()
    {
        return loadOptionsModel;
    }

    public final void setLoadOptionsModel(ReadonlyLoadOptionsModel loadOptionsModel)
    {
        this.loadOptionsModel = loadOptionsModel;
    }

    @Override
    public final @NotNull EventListeners<ProjectOpenedListener> projectOpenedListeners()
    {
        return projectOpened;
    }

    @Override
    public final @NotNull EventListeners<ProjectSavedListener> projectSavedListeners()
    {
        return projectSaved;
    }

    @Override
    public final EventListeners<ProjectLoadedListener> projectLoadedListeners()
    {
        return handler.projectLoadedListeners();
    }

    @Override
    public final EventListeners<ProjectProcessedListener> projectProcessedListeners()
    {
        return handler.projectProcessedListeners();
    }

    @Override
    public final @NotNull EventListeners<ProjectClosedListener> projectClosedListeners()
    {
        return projectClosed;
    }

    @Override
    public final ReadonlyImageBasedRenderable<? extends Context<?>> getRenderableForShader(ShaderInfo shader)
    {
        return handler.getRenderableForShader(shader);
    }

    @Override
    public final @Nullable ViewSet getLoadedViewSetOrNull()
    {
        return handler.getLoadedViewSet();
    }

    @Override
    public final @Nullable ReadonlyVertexGeometry getLoadedGeometry()
    {
        return handler.getLoadedGeometry();
    }

    @Override
    public final @Nullable ReadonlyImageBasedRenderable<?> getMainRenderable()
    {
        return handler.getMainRenderable();
    }

    @Override
    public final @Nullable File getViewSetFile()
    {
        return currentViewSetFile;
    }

    @Override
    public final @Nullable File getProjectFile()
    {
        return currentProjectFile;
    }

    @Override
    public final boolean isProjectOpen()
    {
        return currentProjectFile != null;
    }

    private static void notifyCallback(Runnable finishedCallback, Consumer<Throwable> errorCallback, @Nullable Throwable failure)
    {
        try
        {
            if (failure == null)
            {
                finishedCallback.run();
            }
            else
            {
                errorCallback.accept(failure);
            }
        }
        catch (RuntimeException | AssertionError e)
        {
            LOG.error("Project load callback failed.", e);
        }
    }

    private void requestLoad(String projectName, Runnable loader, Consumer<Throwable> errorCallback)
    {
        // need to check for conflicting process early so crucial info isn't unloaded
        if (Rendering.hasBlockingRequest())
        {
            progressMonitor.blocked();
            notifyCallback(() -> {}, errorCallback, new IllegalStateException("Another graphics request is in progress."));
            return;
        }

        closeProject(() ->
        {
            // Start the progress monitor immediately to reduce the risk of race conditions.
            progressMonitor.start();

            new Thread(() ->
            {
                // Wait to notify that the project is opened until we're actually ready to start loading.
                try
                {
                    projectOpened.notify(new ProjectOpenedEvent(projectName));
                }
                catch (RuntimeException | Error e)
                {
                    progressMonitor.fail(e);
                    notifyCallback(() -> {}, errorCallback, e);
                    throw e;
                }
                loader.run();
            }, "Project Loading Thread").start();
        });
    }

    @Override
    public final void requestLoadFromLooseFiles(File newProjectFile, String internalName, File xmlFile, ViewSetLoadOptions viewSetLoadOptions)
    {
        requestLoadFromLooseFiles(newProjectFile, internalName, xmlFile, viewSetLoadOptions, () -> {}, e -> {});
    }

    @Override
    public final void requestLoadFromLooseFiles(File newProjectFile, String internalName, File xmlFile, ViewSetLoadOptions viewSetLoadOptions,
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        requestLoad("(Untitled)", () ->
        {
            try
            {
                handler.loadFromLooseFiles(newProjectFile, internalName, xmlFile, viewSetLoadOptions, loadOptionsModel);
                notifyCallback(finishedCallback, errorCallback, null);
            }
            catch (UserCancellationException e)
            {
                LOG.error("loadFromLooseFiles cancelled", e);
                closeProject();
                progressMonitor.cancelComplete(e);
                notifyCallback(finishedCallback, errorCallback, e);
            }
            catch (Exception e)
            {
                LOG.error("loadFromLooseFiles failed", e);
                closeProject();
                progressMonitor.fail(e);
                notifyCallback(finishedCallback, errorCallback, e);
            }
            catch (Error e)
            {
                LOG.error("Error loading project", e);
                progressMonitor.fail(e);
                notifyCallback(finishedCallback, errorCallback, e);
                //noinspection ProhibitedExceptionThrown
                throw e;
            }
        }, errorCallback);
    }

    @Override
    public final void requestHotSwapLooseFiles(String internalName, File xmlFile, @NotNull ViewSetLoadOptions viewSetLoadOptions)
    {
        requestHotSwapLooseFiles(internalName, xmlFile, viewSetLoadOptions, () -> {}, e -> {});
    }

    @Override
    public final void requestHotSwapLooseFiles(String internalName, File xmlFile, @NotNull ViewSetLoadOptions viewSetLoadOptions,
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        requestLoad("(Untitled)", () ->
        {
            try
            {
                viewSetLoadOptions.setUUID(getLoadedViewSetOrNull() != null ? getLoadedViewSetOrNull().getUUID() : null);
                handler.loadFromLooseFiles(currentProjectFile, internalName, xmlFile, viewSetLoadOptions, loadOptionsModel);
                notifyCallback(finishedCallback, errorCallback, null);
            }
            catch (UserCancellationException e)
            {
                LOG.error("hotSwapLooseFiles cancelled", e);
                closeProject();
                progressMonitor.cancelComplete(e);
                notifyCallback(finishedCallback, errorCallback, e);
            }
            catch (Exception e)
            {
                LOG.error("hotSwapLooseFiles failed", e);
                closeProject();
                progressMonitor.fail(e);
                notifyCallback(finishedCallback, errorCallback, e);
            }
            catch (Error e)
            {
                LOG.error("Error loading project", e);
                progressMonitor.fail(e);
                notifyCallback(finishedCallback, errorCallback, e);
                //noinspection ProhibitedExceptionThrown
                throw e;
            }
        }, errorCallback);
    }

    @Override
    public final void requestLoadFromMetashapeModel(File newProjectFile, MetashapeModel model)
    {
        requestLoadFromMetashapeModel(newProjectFile, model, () -> {}, e -> {});
    }

    @Override
    public final void requestLoadFromMetashapeModel(File newProjectFile, MetashapeModel model,
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        requestLoad("(Untitled)", () ->
        {
            try
            {
                handler.loadFromMetashapeModel(newProjectFile, model, loadOptionsModel);
                notifyCallback(finishedCallback, errorCallback, null);
            }
            catch (UserCancellationException e)
            {
                LOG.error("loadFromMetashapeModel cancelled", e);
                closeProject();
                progressMonitor.cancelComplete(e);
                notifyCallback(finishedCallback, errorCallback, e);
            }
            catch (Exception e)
            {
                LOG.error("loadFromMetashapeModel failed", e);
                closeProject();
                progressMonitor.fail(e);
                notifyCallback(finishedCallback, errorCallback, e);
            }
            catch (Error e)
            {
                LOG.error("Error loading project", e);
                progressMonitor.fail(e);
                notifyCallback(finishedCallback, errorCallback, e);
                //noinspection ProhibitedExceptionThrown
                throw e;
            }
        }, errorCallback);
    }

    @Override
    public final void requestLoadExistingProject(@NotNull File projectFile)
    {
        requestLoadExistingProject(projectFile, () -> {}, e -> {});
    }

    @Override
    public final void requestLoadExistingProject(@NotNull File projectFile, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        requestLoad(projectFile.getName(), () -> loadExistingProject(projectFile, finishedCallback, errorCallback), errorCallback);
    }

    private void loadExistingProject(@NotNull File projectFile, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        try
        {
            // open the project, update the recent files list & recentDirectory, disable shaders which aren't useful until processing textures
            RecentProjects.getInstance().setMostRecentDirectory(projectFile.getParentFile());

            if (projectFile.getName().endsWith(".vset"))
            {
                requestViewSetLoad(projectFile, projectFile, finishedCallback, errorCallback);
            }
            else
            {
                Document document = openProjectFileAsXMLDocument(projectFile);

                Global.state().getProjectModel().parseXMLDocument(document,
                    () ->
                    {
                        try
                        {
                            File vsetFile = new File(projectFile.getParent(), getViewSetFilenameFromXMLDocument(document));
                            requestViewSetLoad(projectFile, vsetFile, finishedCallback, errorCallback);
                        }
                        catch (IOException e)
                        {
                            existingProjectLoadFail(e, errorCallback);
                        }
                    },
                    e -> existingProjectLoadFail(e, errorCallback));
            }
        }
        catch (RuntimeException | SAXException | IOException | ParserConfigurationException e)
        {
            existingProjectLoadFail(e, errorCallback);
        }
        catch (Error e)
        {
            LOG.error("Error loading project", e);
            progressMonitor.fail(e);
            notifyCallback(finishedCallback, errorCallback, e);
            throw e;
        }
    }

    private void requestViewSetLoad(@NotNull File projectFile, File vsetFile, Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        new Thread(() -> loadViewSetFile(projectFile, vsetFile, finishedCallback, errorCallback), VIEW_SET_LOADING_THREAD_NAME).start();
    }

    private void existingProjectLoadFail(Exception e, Consumer<Throwable> errorCallback)
    {
        closeProject();
        progressMonitor.fail(e);
        Global.state().getProjectModel().error(OPEN_PROJECT_ERROR_MESSAGE, e);
        notifyCallback(() -> {}, errorCallback, e);
    }

    private void loadViewSetFile(@NotNull File projectFile, @NotNull File vsetFile,
        Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        try
        {
            currentProjectFile = projectFile;
            currentViewSetFile = vsetFile;

            RecentProjects.getInstance().addToRecentFiles(projectFile.getAbsolutePath());

            if (Objects.equals(projectFile.getParentFile(), vsetFile.getParentFile()))
            {
                // VSET file is the project file or they're in the same directory.
                // Use a supporting files directory underneath by default
                File supportingFilesDirectory = getDefaultSupportingFilesDirectory(projectFile);
                handler.loadFromVSETFile(vsetFile.getPath(), vsetFile, supportingFilesDirectory, loadOptionsModel);
            }
            else
            {
                // VSET file is presumably already in a supporting files directory, so just use that directory by default
                handler.loadFromVSETFile(vsetFile.getPath(), vsetFile, vsetFile.getParentFile(), loadOptionsModel);
            }
            notifyCallback(finishedCallback, errorCallback, null);
        }
        catch (UserCancellationException e)
        {
            LOG.info("Project load cancelled", e);
            closeProject();
            progressMonitor.cancelComplete(e);
            notifyCallback(finishedCallback, errorCallback, e);
        }
        catch (Exception e)
        {
            LOG.error("Error loading project", e);
            closeProject();
            progressMonitor.fail(e);
            notifyCallback(finishedCallback, errorCallback, e);
        }
        catch (Error e)
        {
            LOG.error("Error loading project", e);
            progressMonitor.fail(e);
            notifyCallback(finishedCallback, errorCallback, e);
            //noinspection ProhibitedExceptionThrown
            throw e;
        }
    }

    @Override
    public final void saveProject(@NotNull File projectFile, @Nullable Runnable finishedCallback) throws IOException
    {
        ViewSet viewSet = getLoadedViewSet();

        // Remember original sample locations file before changing the view set location.
        File originalSampleLocations = ImageCache.getSampleLocationsFile(viewSet);

        setViewsetDirectories(projectFile, viewSet);

        progressMonitor.setStageCount(1);
        progressMonitor.setStage(0, "Saving project...");
        progressMonitor.setFinishingUpText("This shouldn't take long...");

        copyMasks();
        copyModelAndTextures();

        RecentProjects.getInstance().setMostRecentDirectory(projectFile.getParentFile());

        File filesDirectory = getDefaultSupportingFilesDirectory(projectFile);
        filesDirectory.mkdirs();
        viewSet.setSupportingFilesDirectory(filesDirectory);

        if (projectFile.getName().toLowerCase(Locale.ROOT).endsWith(".vset"))
        {
            viewSet.setRootDirectory(projectFile.getParentFile());
            handler.saveToVSETFile(projectFile);
            currentViewSetFile = projectFile;
        }
        else
        {
            viewSet.setRootDirectory(filesDirectory);

            File vsetFile = new File(filesDirectory, projectFile.getName() + ".vset");
            handler.saveToVSETFile(vsetFile);
            currentViewSetFile = vsetFile;

            saveXMLProject(projectFile, vsetFile);
        }

        currentProjectFile = projectFile;
        projectSaved.notify(new ProjectSavedEvent(projectFile.getName()));

        File newSampleLocations = ImageCache.getSampleLocationsFile(viewSet);

        // After setting new root directory, copy original sample locations file to new location if they're not the same.
        if (originalSampleLocations.exists() && !Objects.equals(originalSampleLocations, newSampleLocations))
        {
            try
            {
                Files.copy(originalSampleLocations.toPath(), newSampleLocations.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            catch (IOException e)
            {
                LOG.error("Error occurred while copying sample locations file.", e);
            }
        }

        // Export glTF for Kintsugi 3D Viewer even if not requested
        // TODO: ensure that GLTF texture filenames match default material texture names;
        //  otherwise might not work when launching Kintsugi 3D Viewer from Builder.
        handler.saveGLTF(Objects.requireNonNull(getLoadedViewSet().getSupportingFilesDirectory(),
                "No supporting files directory specified."),
            /* defaults */ new ExportSettings(), progressMonitor);

        // Save textures and basis funtions (will be deferred to graphics thread).
        handler.saveAllMaterialFiles(getLoadedViewSet().getSupportingFilesDirectory(), finishedCallback);

        // Add to recent files
        RecentProjects.getInstance().addToRecentFiles(projectFile.getAbsolutePath());

        progressMonitor.setStage(1, "Project saved.");
    }

    @Override
    public final @NotNull File getViewSetFileForProject(@NotNull File projectFile) throws IOException
    {
        try
        {
            return new File(projectFile.getParent(),
                getViewSetFilenameFromXMLDocument(openProjectFileAsXMLDocument(projectFile, new ErrorsAsWarningsLogger())));
        }
        catch (ParserConfigurationException | SAXException e)
        {
            throw new IOException(e);
        }
    }

    private static Document openProjectFileAsXMLDocument(File projectFile, ErrorHandler errorHandler)
        throws SAXException, IOException, ParserConfigurationException
    {
        return XMLHelper.getDocumentBuilder(errorHandler).parse(projectFile);
    }

    private static Document openProjectFileAsXMLDocument(File projectFile)
        throws SAXException, IOException, ParserConfigurationException
    {
        return openProjectFileAsXMLDocument(projectFile, new ErrorLogger());
    }

    private static @NotNull String getViewSetFilenameFromXMLDocument(@NotNull Document document) throws IOException
    {
        Node vsetNode = document.getElementsByTagName("ViewSet").item(0);
        if (vsetNode instanceof Element)
        {
            return ((Element) vsetNode).getAttribute("src")
                .replace('/', File.separatorChar).replace('\\', File.separatorChar); // Normalize Windows to Mac/Linux and vice versa
        }
        else
        {
            throw new IOException("Error while processing the ViewSet element.");
        }
    }

    private static void saveXMLProject(@NotNull File projectFile, @NotNull File vsetFile) throws IOException
    {
        try
        {
            Document document = Global.state().getProjectModel().toXMLDocument();
            Element rootElement = document.getDocumentElement();

            Element vsetElement = document.createElement("ViewSet");
            vsetElement.setAttribute("src", projectFile.getAbsoluteFile().getParentFile().toPath().toAbsolutePath()
                .relativize(vsetFile.toPath().toAbsolutePath()).toString());
            rootElement.appendChild(vsetElement);

            Transformer transformer = TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");

            try (OutputStream out = new FileOutputStream(projectFile))
            {
                transformer.transform(new DOMSource(document), new StreamResult(out));
            }
        }
        catch (TransformerException | ParserConfigurationException e)
        {
            throw new IOException(e);
        }
    }

    private void setViewsetDirectories(@Nullable File projectFile, @NotNull ViewSet viewSet)
    {
        if (projectFile != null)
        {
            File filesDirectory = getDefaultSupportingFilesDirectory(projectFile);
            filesDirectory.mkdirs();

            if (Objects.equals(currentViewSetFile, projectFile)) // Saved as a VSET
            {
                viewSet.setRootDirectory(projectFile.getParentFile());
            }
            else // Saved as a Kintsugi 3D project
            {
                viewSet.setRootDirectory(filesDirectory);
            }

            // Requires root directory to be previously assigned
            viewSet.setSupportingFilesDirectory(filesDirectory);
        }
    }

    @Override
    public final @Nullable EncodableColorImage loadEnvironmentMap(File environmentMapFile) throws FileNotFoundException
    {
        return handler.loadEnvironmentMap(environmentMapFile);
    }

    @Override
    public final void loadBackplate(File backplateFile) throws FileNotFoundException
    {
        handler.loadBackplate(backplateFile);
    }

    private static @NotNull File getDefaultSupportingFilesDirectory(@NotNull File projectFile)
    {
        return new File(projectFile.getParentFile(), projectFile.getName() + ".files");
    }

    @Override
    public final void closeProject()
    {
        closeProject(() -> {});
    }

    /**
     *
     * @param onCloseComplete May block the UI thread.
     */
    @Override
    public final void closeProject(Runnable onCloseComplete)
    {
        Rendering.clearQueue();
        cancellationMonitor.requestCancellation(() ->
        {
            currentViewSetFile = null;
            currentProjectFile = null;

            // A "project opened" event might have fired even if no view set or project file have been set yet.
            // Because of this, project closed needs to fire even if no project is open.
            projectClosed.notify(new ProjectClosedEvent());

            handler.unload(() ->
            {
                Global.state().getProjectModel().reset(onCloseComplete); // clear and set up defaults for the next load.
            });
        });
    }

    @Override
    public final boolean hasLoadedRenderable()
    {
        return handler != null && handler.isRenderableLoaded();
    }

    @Override
    public final boolean isInitialized()
    {
        return handler != null;
    }

    /**
     * Checks for whether srcFile is null before copying into destDir.
     *
     * @param srcFile
     * @param destDir
     */
    private static void copyFileSafe(@Nullable File srcFile, @NotNull File destDir)
    {
        if (srcFile != null)
        {
            try
            {
                File destFile = new File(destDir, srcFile.getName());
                Files.copy(srcFile.toPath(), destFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            catch (IOException e)
            {
                LOG.error("Failed to copy {} to {}", srcFile.getName(), destDir.getPath());
            }
        }
    }

    /**
     * Copies masks to an appropriate supporting files directory and changes the masks directory accordingly.
     * If the masks were previously stored in a ZIP file, they will be unzipped to the new masks directory.
     * Masks will be validated (see validateMasks()) as a result of this operation, possibly changing the recorded mask file name
     * based on the mask files that are actually found (or eliminating masks if missing).
     */
    private void copyMasks()
    {
        ViewSet viewSet = getLoadedViewSet();
        File masksSrcDir = viewSet.getMasksDirectory();
        if (masksSrcDir == null)
        {
            return;
        }

        // Grab reference first just in case for thread synchronization.
        File masksDestinationDir = getMasksDestinationDirectory(viewSet);

        // Unzip masks if needed
        if (masksSrcDir.toString().endsWith(".zip"))
        {
            LOG.info("Unzipping masks folder...");
            try
            {
                // Just unzip everything for efficiency; could clean up any unused files (i.e. non-masks) but probably not necessary
                UnzipHelper.unzipToDirectory(masksSrcDir, masksDestinationDir, new DefaultProgressMonitor());

                // Use the destination directory as the masks directory for validating (and thereafter)
                viewSet.setMasksDirectory(masksDestinationDir);

                // Make sure the masks are there after unzipping (might change the mask filenames stored)
                viewSet.validateMasks();
            }
            catch (IOException e)
            {
                LOG.error("Failed to unzip masks.", e);
            }
        }
        else
        {
            // Validate masks first to make sure we're copying the right files (might change the mask filenames stored)
            viewSet.validateMasks();

            // Copy the list for thread safety without blocking while it copies all the files.
            Iterable<View> viewsCopy = viewSet.getViews();

            // Copy the files that were actually found
            for (View view : viewsCopy)
            {
                File maskSrcFile = view.getMaskFile();
                copyFileSafe(maskSrcFile, masksDestinationDir);
            }

            // Use the destination directory as the masks directory to use from now on.
            viewSet.setMasksDirectory(masksDestinationDir);
        }
    }

    private static @NotNull File getMasksDestinationDirectory(@NotNull ReadonlyViewSet viewSet)
    {
        File masksDestParentDir = viewSet.getSupportingFilesDirectory();

        File masksDestinationDir;
        if (masksDestParentDir != null)
        {
            masksDestinationDir = new File(masksDestParentDir, "masks");
        }
        else
        {
            masksDestinationDir = new File(
                ApplicationFolders.getExtensionDirectory().resolve("kintsugi3d.builder.masks").toFile(),
                viewSet.getUUID().toString());
        }

        masksDestinationDir.mkdirs();
        return masksDestinationDir;
    }

    /**
     * Copies model and textures to an appropriate supporting files directory and changes the model directory accordingly.
     * If the model and textures were previously stored in a ZIP file, they will be unzipped to the new model directory.
     */
    private void copyModelAndTextures()
    {
        ViewSet viewSet = getLoadedViewSet();

        // Grab reference first just in case for thread synchronization.
        File modelDestParentDir = viewSet.getSupportingFilesDirectory();

        File modelDestDir;
        if (modelDestParentDir != null)
        {
            modelDestDir = new File(modelDestParentDir, "model");
        }
        else
        {
            modelDestDir = new File(
                ApplicationFolders.getExtensionDirectory().resolve("kintsugi3d.builder.model").toFile(),
                viewSet.getUUID().toString());
        }

        modelDestDir.mkdirs();

        // Grab copy for thread synchronization, just in case.
        File geometryFile = viewSet.getGeometryFile();

        if (geometryFile != null)
        {
            // Unzip model and textures if needed
            if (geometryFile.toString().endsWith(".zip"))
            {
                // Assuming a Metashape-zipped PLY model called "mesh.ply".
                LOG.info("Unzipping model folder...");
                try
                {
                    // Just unzip everything for efficiency; could clean up any unused files but probably not necessary
                    UnzipHelper.unzipToDirectory(geometryFile, modelDestDir, new DefaultProgressMonitor());

                    viewSet.setGeometryFile(new File(modelDestDir, "mesh.ply"));

                    // Copy textures from the destination directory.
                    copyTextures(modelDestDir);
                }
                catch (IOException e)
                {
                    LOG.error("Failed to unzip model / textures.", e);
                }
            }
            else
            {
                copyFileSafe(geometryFile, modelDestDir);

                for (var resource : viewSet.getResourceMap().entrySet())
                {
                    if (resource.getKey().startsWith("texture."))
                    {
                        copyFileSafe(resource.getValue(), modelDestDir);
                    }
                }

                // Use the destination directory as the model directory to use from now on.
                viewSet.setGeometryFile(new File(modelDestDir, geometryFile.getName()));

                // Copy textures from the "original" file directory
                copyTextures(geometryFile.getParentFile());
            }
        }
        else
        {
            LOG.warn("Geometry file is null; no model or textures were copied.");
        }
    }

    private void copyTextures(@Nullable File textureDirectory)
    {
        if (textureDirectory != null)
        {
            File metashapeModelXMLFile = new File(textureDirectory, "doc.xml");
            if (metashapeModelXMLFile.exists())
            {
                copyTexturesFromSupplier(new MetashapeTextures(metashapeModelXMLFile));
            }
            else
            {
                ReadonlyVertexGeometry geometry = handler.getLoadedGeometry();

                if (geometry != null)
                {
                    ReadonlyImportedMaterial material = geometry.getMaterial();

                    if (material != null)
                    {
                        copyTexturesFromSupplier(new OBJMaterialTextures(material, textureDirectory));
                    }
                }
            }
        }
    }

    private void copyTexturesFromSupplier(@NotNull TextureSupplier textureSupplier)
    {
        for (Entry<String, File> entry : textureSupplier.getTextures().entrySet())
        {
            copyTexture(entry.getValue(), entry.getKey());
        }
    }

    private void copyTexture(@Nullable File originalFile, String texName)
    {
        if (originalFile != null && originalFile.exists())
        {
            File outTex = TextureResources.getTextureFile(texName, getLoadedViewSet().getSupportingFilesDirectory());
            try
            {
                // Force conversion to PNG.
                ImageHelper.read(originalFile).save("PNG", outTex);
            }
            catch (IOException e)
            {
                LOG.warn("Could not copy {} texture from {}.", texName, originalFile, e);
            }
        }
    }

    @Override
    public final void recalibrateLightIntensity(Runnable finishedCallback, Consumer<Throwable> errorCallback)
    {
        Rendering.runLater(() ->
        {
            try
            {
                ReadonlyImageBasedRenderable<?> mainRenderable = getMainRenderable();
                if (mainRenderable != null)
                {
                    Vector3 lightIntensity = mainRenderable.getResources().determineGlobalLightIntensity();
                    getLoadedViewSet().setAllLightIntensities(lightIntensity);
                }
                else
                {
                    LOG.error("No project loaded: light intensity calibration skipped.");
                }
                finishedCallback.run();
            }
            catch (RuntimeException e)
            {
                errorCallback.accept(e);

                //noinspection ProhibitedExceptionThrown
                throw e;
            }
        });
    }

    @Override
    public final void awaitRecalibrateLightIntensity()
    {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();

        // Since we're skipping the whole eyedropper page, we need to calibrate light intensity here instead so that the option has an effect.
        recalibrateLightIntensity(latch::countDown,
            throwable ->
            {
                error.set(throwable);
                latch.countDown();
            });

        // Intentionally wait until recalibration completes:
        // should not take long and this version wants to block the UI thread to avoid race conditions.
        try
        {
            LOG.info("Awaiting light intensity calibration.");
            if (latch.await(15L, TimeUnit.SECONDS)) // max 15 second timeout.
            {
                if (error.get() == null)
                {
                    LOG.info("Light intensity calibration complete.");
                }
                else
                {
                    String message = "Light intensity recalibration failed.  The project state may not be consistent.  Please try again.";
                    LOG.error(message, error.get());
                    throw new IllegalStateException(message, error.get());
                }
            }
            else
            {
                String message = "Light intensity recalibration timed out.  The project state may not be consistent.  Please try again.";
                LOG.error(message);
                throw new IllegalStateException(message);
            }

        }
        catch (InterruptedException e)
        {
            String message = "Light intensity recalibration interrupted.  The project state may not be consistent.  Please try again.";
            LOG.error(message, e);
            throw new IllegalStateException(message, e);
        }
    }
}
