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

package kintsugi3d.builder.resources.project;

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.ReadonlyViewSet;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.io.*;
import kintsugi3d.builder.io.metashape.MetashapeModel;
import kintsugi3d.builder.rendering.GraphicsRequest;
import kintsugi3d.builder.rendering.Rendering;
import kintsugi3d.builder.resources.project.texture.TextureResources;
import kintsugi3d.builder.util.ApplicationFolders;
import kintsugi3d.gl.builders.ColorTextureBuilder;
import kintsugi3d.gl.builders.ProgramBuilder;
import kintsugi3d.gl.core.*;
import kintsugi3d.gl.geometry.GeometryMode;
import kintsugi3d.gl.geometry.VertexGeometry;
import kintsugi3d.gl.interactive.DefaultProgressMonitor;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import kintsugi3d.gl.nativebuffer.NativeDataType;
import kintsugi3d.gl.nativebuffer.NativeVectorBuffer;
import kintsugi3d.gl.nativebuffer.NativeVectorBufferFactory;
import kintsugi3d.gl.util.ImageHelper;
import kintsugi3d.gl.vecmath.IntVector2;
import kintsugi3d.gl.vecmath.Matrix4;
import kintsugi3d.gl.vecmath.Vector3;
import kintsugi3d.util.ImageFinder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.xml.stream.XMLStreamException;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.text.MessageFormat;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.Objects;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Consumer;

/**
 * A class that encapsulates all of the GPU resources like vertex buffers, uniform buffers, and textures for a given
 * project instance and provides helper methods for applying these resources in typical use cases.
 *
 * @param <ContextType>
 */
public final class GraphicsResourcesImageSpace<ContextType extends Context<ContextType>>
    extends ImageBasedGraphicsResourcesBase<ContextType>
    implements ReadonlyGraphicsResourcesImageSpace<ContextType>, ImageBasedGraphicsResources<ContextType>
{
    private static final boolean MULTITHREAD_PREVIEW_IMAGE_GENERATION = false;

    private static final Logger LOG = LoggerFactory.getLogger(GraphicsResourcesImageSpace.class);

    // Used for evaluating distance from primary view when depth textures are not present.
    private static final int DEPTH_SAMPLE_SIZE = 512;

    /**
     * A GPU buffer containing projection transformations defining the intrinsic properties of each camera.
     */
    private final @Nullable UniformBuffer<ContextType> cameraProjectionBuffer;

    /**
     * A GPU buffer containing for every view an index designating the projection transformation that should be used for each view.
     */
    private final @Nullable UniformBuffer<ContextType> cameraProjectionIndexBuffer;

    private final @Nullable Texture3D<ContextType> colorTextures;

    /**
     * A depth texture array containing a depth image for every view.
     */
    private final @Nullable Texture3D<ContextType> depthTextures;

    /**
     * A depth texture array containing a shadow map for every view.
     */
    private final @Nullable Texture3D<ContextType> shadowTextures;

    /**
     * A GPU buffer containing the matrices that were used for each shadow map in the shadowTextures array.
     */
    private final @Nullable UniformBuffer<ContextType> shadowMatrixBuffer;

    public static final class Builder<ContextType extends Context<ContextType>>
    {
        private final ContextType context;
        private ViewSet viewSet;
        private @Nullable VertexGeometry geometry;
        private File imageDirectoryOverride;
        private ReadonlyLoadOptionsModel imageLoadOptions;
        private @NotNull ProgressMonitor progressMonitor = new DefaultProgressMonitor();
        private double[] linearLuminanceValues;
        private byte[] encodedLuminanceValues;
        private @Nullable String orientationViewName;

        private Builder(ContextType context)
        {
            this.context = context;
        }

        private void updateViewSetFromImageLoadOptions()
        {
            if (viewSet != null && imageLoadOptions != null)
            {
                viewSet.setPreviewImageResolution(imageLoadOptions.getPreviewImageWidth(), imageLoadOptions.getPreviewImageHeight());
                String directoryName = String.format("%s/_%dx%d", viewSet.getUUID().toString(), imageLoadOptions.getPreviewImageWidth(), imageLoadOptions.getPreviewImageHeight());

                viewSet.setRelativePreviewImagePathName(new File(ApplicationFolders.getPreviewImagesRootDirectory().toFile(), directoryName).toString());
            }
        }

        public @NotNull Builder<ContextType> setOrientationView(@SuppressWarnings("ParameterHidesMemberVariable") @Nullable String orientationViewName, double rotation)
        {
            this.orientationViewName = orientationViewName;
            viewSet.setOrientationViewRotationDegrees(rotation);
            return this;
        }

        public @NotNull Builder<ContextType> setImageLoadOptions(ReadonlyLoadOptionsModel imageLoadOptions)
        {
            this.imageLoadOptions = imageLoadOptions;

            updateViewSetFromImageLoadOptions();

            return this;
        }

        public @NotNull Builder<ContextType> setProgressMonitor(@NotNull ProgressMonitor progressMonitor)
        {
            this.progressMonitor = progressMonitor;
            return this;
        }

        @SuppressWarnings("ParameterHidesMemberVariable")
        public @NotNull Builder<ContextType> setTonemapping(double @NotNull [] linearLuminanceValues, byte @NotNull [] encodedLuminanceValues)
        {
            this.linearLuminanceValues = Arrays.copyOf(linearLuminanceValues, linearLuminanceValues.length);
            this.encodedLuminanceValues = Arrays.copyOf(encodedLuminanceValues, encodedLuminanceValues.length);
            return this;
        }

        public @NotNull Builder<ContextType> loadVSETFile(@NotNull File vsetFile, File supportingFilesDirectory) throws IOException, MeshImportException
        {
            viewSet = ViewSetReaderFromVSET.getInstance().readFromFile(vsetFile, supportingFilesDirectory).finish();
            updateViewSetFromImageLoadOptions();
            loadAndValidateGeometry();
            return this;
        }

        private static @NotNull ViewSetReader getReaderForFile(@NotNull File cameraFile)
        {
            if (cameraFile.getName().endsWith(".xml")) // Agisoft Metashape
            {
                return ViewSetReaderFromAgisoftXML.getInstance();
            }
            else if (cameraFile.getName().endsWith(".csv")) // RealityCapture
            {
                return ViewSetReaderFromRealityCaptureCSV.getInstance();
            }
            else
            {
                throw new IllegalArgumentException(MessageFormat.format("Unrecognized file extension for camera calibration: {0}", cameraFile));
            }
        }

        // images are defined in the load options
        public @NotNull Builder<ContextType> loadLooseFiles(@NotNull File cameraFile, @NotNull ViewSetLoadOptions viewSetLoadOptions) throws Exception
        {
            return loadLooseFiles(getReaderForFile(cameraFile), cameraFile, viewSetLoadOptions);
        }

        // images are defined in the load options
        public @NotNull Builder<ContextType> loadLooseFiles(@NotNull ViewSetReader reader, @NotNull File cameraFile, @NotNull ViewSetLoadOptions viewSetLoadOptions) throws Exception
        {
            // Load view set
            viewSet = reader.readFromFile(cameraFile, viewSetLoadOptions)
                .finish();

            updateViewSetFromImageLoadOptions();
            loadAndValidateGeometry();
            return this;
        }

        /**
         * @param model
         * @return
         * @throws IOException
         */
        public @NotNull Builder<ContextType> loadFromMetashapeModel(@NotNull MetashapeModel model)
            throws IOException, MeshImportException, XMLStreamException, MissingImagesException
        {
            viewSet = ViewSetReaderFromAgisoftXML
                .loadViewsetFromChunk(model.getChunk(), model.getLoadPreferences().getDisabledImageFiles())
                .finish();
            updateViewSetFromImageLoadOptions();
            loadAndValidateGeometry();
            return this;
        }

        private @NotNull VertexGeometry loadAndValidateGeometry() throws IOException, MeshImportException
        {
            File geometryFile = viewSet.getGeometryFile();
            if (geometryFile != null)
            {
                geometry = VertexGeometry.createFromGeometryFile(geometryFile);

                if (geometry == null)
                {
                    throw new MeshImportException(MessageFormat.format("Unsupported geometry file: {0}", geometryFile));
                }

                if (!geometry.hasNormals())
                {
                    throw new MeshImportException("Imported Object has no Normals");
                }

                if (!geometry.hasTexCoords())
                {
                    throw new MeshImportException("Imported Object has no Texture Coordinates");
                }

                return geometry;
            }
            else
            {
                throw new IllegalArgumentException("Geometry file may not be null.");
            }
        }

        public ViewSet getViewSet()
        {
            return viewSet;
        }

        public @Nullable VertexGeometry getGeometry()
        {
            return geometry;
        }

        public @NotNull Builder<ContextType> useExistingViewSet(ViewSet existingViewSet)
        {
            viewSet = existingViewSet;

            if (geometry != null)
            {
                viewSet.setGeometryFile(geometry.getFilename());
            }

            return this;
        }

        public @NotNull Builder<ContextType> useExistingGeometry(VertexGeometry existingGeometry)
        {
            geometry = existingGeometry;

            if (viewSet != null)
            {
                viewSet.setGeometryFile(geometry.getFilename());
            }

            return this;
        }

        public @NotNull Builder<ContextType> overrideImageDirectory(File imageDirectory)
        {
            imageDirectoryOverride = imageDirectory;
            return this;
        }

        /**
         * Must NOT be called on the rendering thread, because it needs to queue rendering jobs and wait for them to finish.
         * If called on the rendering thread, this will deadlock since the jobs never run while waiting.
         * @return
         * @throws IOException
         * @throws UserCancellationException
         */
        public @NotNull Builder<ContextType> generateAllPreviewImages() throws IOException, UserCancellationException
        {
            if (viewSet != null)
            {
                GraphicsResourcesImageSpace.generateAllPreviewImages(
                    viewSet, progressMonitor, imageLoadOptions.getMaxLoadingThreads());
            }

            return this;
        }

        public @NotNull GraphicsResourcesImageSpace<ContextType> create() throws IOException, MeshImportException, UserCancellationException
        {
            if ((linearLuminanceValues != null) && (encodedLuminanceValues != null))
            {
                viewSet.setLuminanceEncoding(linearLuminanceValues, encodedLuminanceValues);
            }

            if (imageDirectoryOverride != null)
            {
                viewSet.setFullResImageDirectory(imageDirectoryOverride);
            }

            if (orientationViewName != null)
            {
                viewSet.setOrientationViewByName(orientationViewName);
            }

            VertexGeometry validatedGeometry;
            File geometryFile = viewSet.getGeometryFile();
            if (geometry == null && geometryFile != null)
            {
                // Load geometry if it wasn't specified but a view set was.
                validatedGeometry = loadAndValidateGeometry();
            }
            else
            {
                validatedGeometry = geometry;
            }

            return new GraphicsResourcesImageSpace<>(context, viewSet, validatedGeometry, imageLoadOptions, progressMonitor);
        }
    }

    public static <ContextType extends Context<ContextType>> @NotNull Builder<ContextType> getBuilderForContext(ContextType context)
    {
        return new Builder<>(context);
    }

    private GraphicsResourcesImageSpace(@NotNull ContextType context, @NotNull ViewSet viewSet, @NotNull VertexGeometry geometry,
                                        @Nullable ReadonlyLoadOptionsModel loadOptions, @NotNull ProgressMonitor progressMonitor) throws IOException, UserCancellationException
    {
        // IAN: This super call should be creating the geometry
        super(new GraphicsResourcesCommon<>(context, viewSet, geometry,
                (loadOptions != null) ? loadOptions.getTextureLoadOptions() : new TextureLoadOptions()),
            true);

        try
        {
            // getViews makes a copy; save it here since we'll need it a couple times.
            // Includes both enabled and disabled views which will all be allocated on the GPU.
            Collection<View> views = viewSet.getViews();

            // Read the images from a file
            if (loadOptions != null && loadOptions.areColorImagesRequested() && viewSet.getFullResImageDirectory() != null
                && viewSet.getGPUBufferSize() > 0)
            {
                Date timestamp = new Date();

                int width;
                int height;

                // Use preview-resolution images for the texture array due to VRAM limitations
                try
                {
                    View primaryView = viewSet.getPrimaryView();
                    if (primaryView != null)
                    {
                        File imageFile = primaryView.findPreviewImageFile();
                        IntVector2 dimensions = ImageHelper.dimensionsOf(imageFile);

                        width = dimensions.x;
                        height = dimensions.y;
                    }
                    else
                    {
                        // Fallback if there's no primary view (i.e. if there's no views at all)
                        width = loadOptions.getPreviewImageWidth();
                        height = loadOptions.getPreviewImageHeight();
                    }
                }
                catch (FileNotFoundException e)
                {
                    // Need to regenerate preview-resolution images
                    width = loadOptions.getPreviewImageWidth();
                    height = loadOptions.getPreviewImageHeight();
                }

                ColorTextureBuilder<ContextType, ? extends Texture3D<ContextType>> textureArrayBuilder =
                    context.getTextureFactory().build2DColorTextureArray(width, height, viewSet.getGPUBufferSize());
                loadOptions.configureColorTextureBuilder(textureArrayBuilder);
                colorTextures = textureArrayBuilder.createTexture();

                progressMonitor.setStage(0, "Loading preview-resolution images...");
                progressMonitor.setMaxProgress(viewSet.getViewCount());

                int progressCount = 0;

                for (View view : views)
                {
                    progressMonitor.setProgress(progressCount, MessageFormat.format("{0} ({1}/{2})",
                        view, progressCount + 1, viewSet.getViewCount()));
                    progressMonitor.allowUserCancellation();

                    try
                    {
                        File imageFile = findOrGeneratePreviewImageFile(view);

                        colorTextures.loadLayer(view.getGPUViewIndex(), imageFile, true);
                    }
                    catch (FileNotFoundException e)
                    {
                        // If the file is not found, continue and try to load other images.
                        LOG.error("Failed to load image.", e);
                    }

                    progressCount++;
                }

                progressMonitor.setProgress(viewSet.getViewCount(), "All images loaded.");

                LOG.info("View Set textures loaded in {} milliseconds.", new Date().getTime() - timestamp.getTime());
            }
            else
            {
                colorTextures = null;
            }

            progressMonitor.setStage(1, "Finished loading images.");

            // Store the camera projections in a uniform buffer
            if (viewSet.getCameraProjectionData() != null)
            {
                // Create the uniform buffer
                cameraProjectionBuffer = context.createUniformBuffer();
                cameraProjectionBuffer.setData(viewSet.getCameraProjectionData());
            }
            else
            {
                cameraProjectionBuffer = null;
            }

            // Store the camera projection indices in a uniform buffer
            if (viewSet.getCameraProjectionIndexData() != null)
            {
                cameraProjectionIndexBuffer = context.createUniformBuffer();
                cameraProjectionIndexBuffer.setData(viewSet.getCameraProjectionIndexData());
            }
            else
            {
                cameraProjectionIndexBuffer = null;
            }

            if (loadOptions != null && loadOptions.getDepthImageWidth() != 0 && loadOptions.getDepthImageHeight() != 0)
            {
                if (loadOptions.areDepthImagesRequested())
                {
                    // Build depth textures for each view
                    depthTextures = context.getTextureFactory().build2DDepthTextureArray(
                            loadOptions.getDepthImageWidth(), loadOptions.getDepthImageHeight(), viewSet.getGPUBufferSize())
                        .createTexture();

                    try
                        (
                            // Don't automatically generate any texture attachments for this framebuffer object
                            FramebufferObject<ContextType> depthRenderingFBO =
                                context.buildFramebufferObject(loadOptions.getDepthImageWidth(), loadOptions.getDepthImageHeight())
                                    .createFramebufferObject();

                            // Create a depth map generator -- includes the depth map program and drawable
                            DepthMapGenerator<ContextType> depthMapGenerator =
                                DepthMapGenerator.createFromGeometryResources(getGeometryResources())
                        )
                    {
                        // Render each depth texture
                        for (View view : views)
                        {
                            depthRenderingFBO.setDepthAttachment(depthTextures.getLayerAsFramebufferAttachment(view.getGPUViewIndex()));
                            depthMapGenerator.generateDepthMap(view, depthRenderingFBO);
                        }
                    }
                }
                else
                {
                    depthTextures = null;
                }
            }
            else
            {
                depthTextures = null;
            }

            if (depthTextures != null)
            {
                shadowTextures = context.getTextureFactory().build2DDepthTextureArray(
                        depthTextures.getWidth(), depthTextures.getHeight(), getViewSet().getGPUBufferSize())
                    .createTexture();
                shadowMatrixBuffer = context.createUniformBuffer();

                updateShadowTextures(views);
            }
            else
            {
                shadowTextures = null;
                shadowMatrixBuffer = null;
            }

            viewSet.lightCalibrationChangedListeners().register(event ->
            {
                if (event.wereLightPositionsChanged())
                {
                    Rendering.runLater(() ->
                    {
                        try
                        {
                            updateShadowTextures();
                        }
                        catch (IOException e)
                        {
                            LOG.error("Error updating light calibration:", e);
                        }
                    });
                }
            });
        }
        finally
        {
            // Request that the cache size be updated in case missing preview images were generated while loading.
            // This may affect whether a cleanup prompt is displayed next time Kintsugi opens.
            // This also means that the cache size is typically calculated twice while loading a project
            // (since we also request cache size refresh after generating preview images, before entering this constructor
            // in case cancellation or error occurs in between) but this is a reasonable tradeoff for robustness,
            // especially since the cache size calculation happens in the background and should not interfere with app responsiveness.
            Global.state().getCacheModel().requestCacheSizeRefresh();
        }
    }

    private double getMinDepthForView(@NotNull View view) throws IOException
    {
        if (depthTextures == null)
        {
            try
            (
                FramebufferObject<ContextType> depthRenderingFBO =
                    getContext().buildFramebufferObject(DEPTH_SAMPLE_SIZE, DEPTH_SAMPLE_SIZE)
                        .addDepthAttachment()
                        .createFramebufferObject();

                // Create a depth map generator -- includes the depth map program and drawable
                DepthMapGenerator<ContextType> depthMapGenerator =
                    DepthMapGenerator.createFromGeometryResources(getGeometryResources())
            )
            {
                depthMapGenerator.generateDepthMap(view, depthRenderingFBO);
                return getMinDepthFromTextureReader(depthRenderingFBO.getTextureReaderForDepthAttachment(),
                    view.getContainingViewSet().getRecommendedNearPlane(),
                    view.getContainingViewSet().getRecommendedFarPlane());
            }
        }
        else
        {
            return getMinDepthFromTextureReader(
                depthTextures.getDepthTextureReader(view.getGPUViewIndex()),
                view.getContainingViewSet().getRecommendedNearPlane(),
                view.getContainingViewSet().getRecommendedFarPlane());
        }
    }

    private static double getMinDepthFromTextureReader(
        @NotNull DepthTextureReader textureReader, double nearPlane, double farPlane)
    {
        double minDepth = farPlane;

        short[] depthBufferData = textureReader.read();
        for (short encodedDepth : depthBufferData)
        {
            int nonlinearDepth = 0xFFFF & (int) encodedDepth;
            minDepth = Math.min(minDepth, getLinearDepth(((2.0 * nonlinearDepth) / 0xFFFF) - 1.0, nearPlane, farPlane));
        }
        return minDepth;
    }

    private void updateShadowTextures() throws IOException
    {
        updateShadowTextures(getViewSet().getViews());
    }

    private void updateShadowTextures(@NotNull Iterable<View> views) throws IOException
    {
        if (shadowTextures != null)
        {
            try
            (
                // Don't automatically generate any texture attachments for this framebuffer object
                FramebufferObject<ContextType> depthRenderingFBO =
                    getContext().buildFramebufferObject(shadowTextures.getWidth(), shadowTextures.getHeight())
                        .createFramebufferObject();

                // Load the program
                DepthMapGenerator<ContextType> depthMapGenerator = DepthMapGenerator.createFromGeometryResources(getGeometryResources())
            )
            {
                // Flatten the camera pose matrices into 16-component vectors and store them in the vertex list data structure.
                NativeVectorBuffer flattenedShadowMatrices = NativeVectorBufferFactory.createEmpty(
                    NativeDataType.FLOAT, 16, getViewSet().getGPUBufferSize());

                // Render each depth texture
                for (View view : views)
                {
                    depthRenderingFBO.setDepthAttachment(shadowTextures.getLayerAsFramebufferAttachment(view.getGPUViewIndex()));
                    Matrix4 shadowMatrix = depthMapGenerator.generateShadowMap(view, depthRenderingFBO);

                    int d = 0;
                    for (int col = 0; col < 4; col++) // column
                    {
                        for (int row = 0; row < 4; row++) // row
                        {
                            flattenedShadowMatrices.set(view.getGPUViewIndex(), d, shadowMatrix.get(row, col));
                            d++;
                        }
                    }
                }

                // Create the uniform buffer
                assert shadowMatrixBuffer != null;
                shadowMatrixBuffer.setData(flattenedShadowMatrices);
            }
        }
    }

    private static double getLinearDepth(double nonLinearDepth, double nearPlane, double farPlane)
    {
        return (2 * nearPlane * farPlane) / ((farPlane + nearPlane) - (nonLinearDepth * (farPlane - nearPlane)));
    }

    /**
     * Gets a shader program builder with the following preprocessor defines automatically injected based on the
     * characteristics of this instance:
     * <ul>
     *     <li>CAMERA_POSE_COUNT</li>
     *     <li>LIGHT_COUNT</li>
     *     <li>CAMERA_PROJECTION_COUNT</li>
     *     <li>LUMINANCE_MAP_ENABLED</li>
     *     <li>INVERSE_LUMINANCE_MAP_ENABLED</li>
     *     <li>INFINITE_LIGHT_SOURCES</li>
     *     <li>VISIBILITY_TEST_ENABLED</li>
     *     <li>SHADOW_TEST_ENABLED</li>
     *     <li>IMAGE_BASED_RENDERING_ENABLED</li>
     *     <li>TEXTURE_DIFFUSE</li>
     *     <li>TEXTURE_SPECULAR</li>
     *     <li>TEXTURE_ROUGHNESS</li>
     *     <li>TEXTURE_NORMAL</li>
     * </ul>
     *
     * @return A program builder with all of the above preprocessor defines specified, ready to have the
     * vertex and fragment shaders added as well as any additional application-specific preprocessor definitions.
     */
    @Override
    public ProgramBuilder<ContextType> getShaderProgramBuilder()
    {
        // Determine shader defines here that should apply globally as defaults, but only for image-space source photos.
        // The shader will not reload automatically when these change.
        // The defines can be overridden by the actual shader.
        ProgramBuilder<ContextType> builder = getCommonResources().getShaderProgramBuilder()
            .define("GEOMETRY_MODE", GeometryMode.PROJECT_3D_TO_2D) // should default to this, but just in case
            .define("GEOMETRY_TEXTURES_ENABLED", false) // should default to this, but just in case
            .define("COLOR_APPEARANCE_MODE", ColorAppearanceMode.IMAGE_SPACE); // should default to this, but just in case

        if (depthTextures == null)
        {
            // Override to disable visibility test if no depth textures exist
            builder.define("VISIBILITY_TEST_ENABLED", false);
        }

        if (shadowTextures == null)
        {
            // Override to disable shadow test if no shadow textures exist
            builder.define("SHADOW_TEST_ENABLED", false);
        }

        return builder;
    }

    @Override
    public void setupShaderProgram(@NotNull Program<ContextType> program)
    {
        getCommonResources().setupShaderProgram(program);

        if (colorTextures != null)
        {
            program.setTexture("viewImages", colorTextures);
        }

        if ((cameraProjectionBuffer != null) && (cameraProjectionIndexBuffer != null))
        {
            program.setUniformBuffer("CameraProjections", cameraProjectionBuffer);
            program.setUniformBuffer("CameraProjectionIndices", cameraProjectionIndexBuffer);
        }

        if (depthTextures == null)
        {
            program.setTexture("depthImages", getContext().getTextureFactory().getNullTexture(SamplerType.FLOAT_2D_ARRAY));
        }
        else
        {
            program.setTexture("depthImages", depthTextures);
        }

        if ((shadowMatrixBuffer == null) || (shadowTextures == null))
        {
            program.setTexture("shadowImages", getContext().getTextureFactory().getNullTexture(SamplerType.FLOAT_2D_ARRAY));
        }
        else
        {
            program.setUniformBuffer("ShadowMatrices", shadowMatrixBuffer);
            program.setTexture("shadowImages", shadowTextures);
        }
    }

    @Override
    public @NotNull DrawableResource<ContextType> createDrawable(@NotNull Program<ContextType> program)
    {
        return getGeometryResources().createDrawable(program);
    }

    @Override
    public @NotNull Vector3 determineGlobalLightIntensity()
    {
        ReadonlyViewSet viewSet = getViewSet();
        if (viewSet.getProjectSettings().getBoolean("infiniteLightSources"))
        {
            // Use unit light intensity if light sources don't have inverse-square falloff.
            return new Vector3(1.0f);
        }
        else
        {
            try
            {
                double primaryViewDistance = getMinDepthForView(Objects.requireNonNull(viewSet.getPrimaryView(),
                    "No primary view assigned; cannot determine global light intensity."));
                return new Vector3((float) (primaryViewDistance * primaryViewDistance));
            }
            catch (IOException e)
            {
                LOG.error("Error loading shader to calculate primary view distance", e);
                throw new IllegalStateException("Could not determine global light intensity.", e);
            }
        }
    }

    /**
     * Used to generate all preview and thumbnail images in bulk
     *
     * @param viewSet
     * @throws IOException
     */
    private static void generateAllPreviewImages(@NotNull ViewSet viewSet, @NotNull ProgressMonitor progressMonitor, int maxLoadingThreads)
        throws IOException, UserCancellationException
    {
        if (viewSet.getPreviewWidth() == 0 || viewSet.getPreviewHeight() == 0)
        {
            LOG.warn("Preview width or preview height are 0; skipping preview images");
        }
        else
        {
            LOG.info("Generating preview and thumbnail images...");
            Date timestamp = new Date();

            try
            {
                PreviewImageGenerator previewImageGenerator = PreviewImageGenerator.start(viewSet, progressMonitor);

                if (MULTITHREAD_PREVIEW_IMAGE_GENERATION && maxLoadingThreads > 1)
                {
                    LOG.info("Using {} threads...", maxLoadingThreads);
                    generateAllPreviewImagesMultithread(previewImageGenerator, maxLoadingThreads);
                }
                else // sequential mode
                {
                    generateAllPreviewImagesSequential(previewImageGenerator);
                }

                previewImageGenerator.waitAndFinish();

                LOG.info("Undistorted preview images generated in {} milliseconds.", new Date().getTime() - timestamp.getTime());
            }
            finally
            {
                // Request that the cache size be updated now that we've added to it.
                // This should affect whether a cleanup prompt is displayed next time Kintsugi opens.
                Global.state().getCacheModel().requestCacheSizeRefresh();
            }
        }
    }

    private static void generateAllPreviewImagesSequential(
        @NotNull PreviewImageGenerator previewImageGenerator)
    {
        // Do the undistortion on the rendering thread
        Rendering.runLater(new GraphicsRequest()
        {
            @Override
            public <ContextType extends Context<ContextType>> void executeRequest(@NotNull ContextType context) throws UserCancellationException
            {
                for (View view : previewImageGenerator.getViews())
                {
                    previewImageGenerator.allowUserCancellation();
                    PreviewImages previewImages = previewImageGenerator.forView(view);
                    if (previewImages.doesFullResImageExist() && previewImages.hasMissingFiles())
                    {
                        previewImages.tryCreateMissingFiles(context);
                    }
                }
            }
        });

        LOG.info("Waiting for undistortion to finish on rendering thread");
    }

    private static void generateAllPreviewImagesMultithread(@NotNull PreviewImageGenerator previewImageGenerator, int maxLoadingThreads)
    {
        // Need to use custom ForkJoinPool so that number of threads doesn't go out of control and use up the Java heap space
        ForkJoinPool customThreadPool = new ForkJoinPool(maxLoadingThreads);

        customThreadPool.submit(() -> previewImageGenerator.getViews().stream()
            .parallel() // allow images to be processed in parallel; especially important for ICC transformation if present
            .forEach(view ->
            {
                PreviewImages previewImages = previewImageGenerator.forView(view);
                if (previewImages.doesFullResImageExist() && previewImages.hasMissingFiles())
                {
                    if (previewImages.needsUndistortion())
                    {
                        // Do the undistortion on the rendering thread
                        Rendering.runLater(new GraphicsRequest()
                        {
                            @Override
                            public <ContextType extends Context<ContextType>> void executeRequest(@NotNull ContextType context)
                            {
                                previewImages.tryGenerateUndistortedPreviewImage(context);

                                // Write to a file on another thread so as not to block the rendering thread
                                new Thread(previewImages::tryCreateMissingFiles).start();
                            }
                        });
                    }
                    else
                    {
                        // Fallback to simply resizing without undistorting
                        // Does not require graphics context, so threading is simple.
                        previewImages.tryCreateMissingFilesNoUndistortion();
                    }
                }
            }));

        LOG.info("Finished reading all images; waiting for undistortion to finish on other threads");
    }

    private @NotNull File findOrGeneratePreviewImageFile(@NotNull View view) throws IOException
    {
        try
        {
            // See if the preview image is already there
            return ImageFinder.findImageFile(view.getPreviewImageFile());
        }
        catch (FileNotFoundException e)
        {
            PreviewImageGenerator previewImageGenerator = PreviewImageGenerator.start(getViewSet());
            PreviewImages previewImages = previewImageGenerator.forView(view);

            boolean needsResizing = getViewSet().getPreviewWidth() > 0 && getViewSet().getPreviewHeight() > 0;
            if (previewImages.hasMissingFiles())
            {
                if (previewImages.needsUndistortion())
                {
                    // Distortion exists; undistort.
                    LOG.info("Images require undistortion.");
                }
                else if (needsResizing)
                {
                    LOG.info("Images require resizing, but not undistortion.");
                }
                else
                {
                    // No distortion or preview dimensions, just use the original image.
                    LOG.warn("Images do not require undistortion or resizing (preview width and/or preview height are 0); use full-resolution images instead.");
                }

                // Generate missing files.
                previewImages.tryCreateMissingFiles(getContext());
            }

            if (previewImages.needsUndistortion() || needsResizing)
            {
                return ImageFinder.findImageFile(view.getPreviewImageFile());
            }
            else // No distortion set and preview dimensions are zero: use original (full-resolution) image.
            {
                return ImageFinder.findImageFile(view.getFullResImageFile());
            }
        }
    }

    @Override
    public void replaceTextureResources(
        TextureResources<ContextType> textureResources, Runnable finishedCallback, @NotNull Consumer<@NotNull Throwable> errorCallback)
    {
        getCommonResources().replaceTextureResources(textureResources, finishedCallback, errorCallback);
    }

    @Override
    public void close()
    {
        super.close();

        if (cameraProjectionBuffer != null)
        {
            cameraProjectionBuffer.close();
        }

        if (cameraProjectionIndexBuffer != null)
        {
            cameraProjectionIndexBuffer.close();
        }

        if (colorTextures != null)
        {
            colorTextures.close();
        }

        if (depthTextures != null)
        {
            depthTextures.close();
        }

        if (shadowTextures != null)
        {
            shadowTextures.close();
        }

        if (shadowMatrixBuffer != null)
        {
            shadowMatrixBuffer.close();
        }
    }
}
