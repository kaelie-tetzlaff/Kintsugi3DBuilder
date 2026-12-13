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

package kintsugi3d.builder.resources.project.cache;

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.ReadonlyViewSet;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.io.LoadOptionsModel;
import kintsugi3d.builder.io.SimpleLoadOptionsModel;
import kintsugi3d.builder.io.TextureLoadOptions;
import kintsugi3d.builder.resources.project.ImageBasedGraphicsResourcesBase;
import kintsugi3d.builder.resources.project.SingleCalibratedImageResource;
import kintsugi3d.builder.util.ProjectRandomFactory;
import kintsugi3d.gl.core.*;
import kintsugi3d.gl.geometry.GeometryFramebuffer;
import kintsugi3d.gl.geometry.GeometryTextures;
import kintsugi3d.gl.geometry.ReadonlyVertexGeometry;
import kintsugi3d.gl.interactive.CancellationPassthroughMonitor;
import kintsugi3d.gl.interactive.ProgressMonitor;
import kintsugi3d.gl.interactive.UserCancellationException;
import kintsugi3d.gl.nativebuffer.NativeDataType;
import kintsugi3d.gl.nativebuffer.NativeVectorBuffer;
import kintsugi3d.gl.nativebuffer.NativeVectorBufferFactory;
import kintsugi3d.gl.nativebuffer.ReadonlyNativeVectorBuffer;
import kintsugi3d.gl.util.BufferedImageBuilder;
import kintsugi3d.gl.vecmath.IntVector2;
import kintsugi3d.gl.vecmath.Vector4;
import kintsugi3d.util.FileHelper;
import kintsugi3d.util.ImageFinder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NotDirectoryException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.MessageFormat;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public class ImageCache<ContextType extends Context<ContextType>>
{
    private static final Logger LOG = LoggerFactory.getLogger(ImageCache.class);

    public static final String SAMPLED_PREFIX = "sampled-";
    public static final String BLOCKS_PREFIX = "blocks-";

    private final @NotNull ContextType context;
    private final @NotNull ImageBasedGraphicsResourcesBase<ContextType> resources;
    private final @NotNull ReadonlyImageCacheSettings settings;

    private final @NotNull File projectCacheDirectory;
    private final @NotNull File sampleLocationsFile;

    private @Nullable File sampledDir;
    private @Nullable File blocksDir;

    private final IntVector2 @NotNull [][] sampledPixelCoords;

    /**
     * Set to true only if the constructor successfully read sampleLocations.txt. If the file exists but
     * couldn't be read (e.g. truncated by a previous failed write), the sampled cache must be regenerated.
     */
    private boolean initialized = false;

    public static @NotNull <ContextType extends Context<ContextType>> ImageCache<ContextType> create(
        ImageBasedGraphicsResourcesBase<ContextType> resources, @NotNull ReadonlyImageCacheSettings settings, @NotNull ProgressMonitor monitor)
        throws IOException, UserCancellationException
    {
        ImageCache<ContextType> cache = new ImageCache<>(resources, settings);

        if (!cache.initialized)
        {
            cache.initialize(monitor);
        }

        return cache;
    }

    ImageCache(@NotNull ImageBasedGraphicsResourcesBase<ContextType> resources, @NotNull ReadonlyImageCacheSettings settings)
    {
        context = resources.getContext();
        this.resources = resources;
        this.settings = settings;

        // The cache for each project lives in a folder named after the project's UUID.
        projectCacheDirectory = new File(settings.getCacheParentDirectory(), resources.getViewSet().getUUID().toString());

        // Sample locations depend on the project's random seed, so they are stored alongside the project's
        // supporting files rather than in the cache (so they can be validated against the cached sampled data).
        // The debug.png mask is instead written directly under the UUID directory (next to the sampled and
        // blocks folders), where cache cleanup (see CacheModelBase.deleteFitCacheFiles) expects it.
        sampleLocationsFile = new File(resources.getViewSet().getSupportingFilesDirectory(), "sampleLocations.txt");

        // Square 2D array to store sampled pixel coords.
        sampledPixelCoords = IntStream.range(0, settings.getSampledSize())
            .mapToObj(i -> new IntVector2[settings.getSampledSize()])
            .toArray(IntVector2[][]::new);

        // Check if the sample locations were previously generated, and if so, read them from the file.
        if (sampleLocationsFile.exists())
        {
            try
            {
                readSampleLocationsFromFile();
                determineSampledCacheDirectory(hashSampleLocationsFile());
                determineBlocksCacheDirectory();

                // The cache is only valid if the sampled and block directories exist and match the current
                // random seed, resolutions, and hash of sampleLocations.txt (encoded in their folder names).
                if (sampledDir.isDirectory() && blocksDir.isDirectory())
                {
                    initialized = true; // reading sample locations succeeded and both cache folders matched

                    LOG.info("Using existing cache.");
                }
            }
            catch (IOException | RuntimeException e)
            {
                LOG.error("Error initializing image cache:", e);

                // Reset in case it partially succeeded.
                Arrays.stream(sampledPixelCoords).forEach(column -> Arrays.fill(column, null));
            }
        }
    }

    private void determineSampledCacheDirectory(@NotNull String sampleLocationsHash)
    {
        long randomSeed = resources.getViewSet().getProjectSettings().getLong("randomSeed");

        sampledDir = new File(projectCacheDirectory, String.format("%s%dx%d-%d-%d-%s", SAMPLED_PREFIX,
            settings.getTextureWidth(), settings.getTextureHeight(), randomSeed, settings.getSampledSize(),
            sampleLocationsHash));
    }

    private void determineBlocksCacheDirectory()
    {
        blocksDir = new File(projectCacheDirectory, String.format("%s%d-%d-%d", BLOCKS_PREFIX,
            settings.getTextureWidth(), settings.getTextureHeight(), settings.getTextureSubdiv()));
    }

    private @NotNull String hashSampleLocationsFile() throws IOException
    {
        try
        {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(Files.readAllBytes(sampleLocationsFile.toPath()));

            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte b : bytes)
            {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new IllegalStateException("SHA-256 message digest is unavailable", e);
        }
    }

    public final @NotNull File getCacheDirectory()
    {
        return projectCacheDirectory;
    }

    public final @NotNull File getBlockDirectory(int i, int j)
    {
        return new File(blocksDir, String.format("%d_%d", i, j));
    }

    public final @NotNull ContextType getContext()
    {
        return context;
    }

    public final @NotNull ReadonlyViewSet getViewSet()
    {
        return resources.getViewSet();
    }

    public final @NotNull ReadonlyVertexGeometry getGeometry()
    {
        return resources.getGeometry();
    }

    public final @NotNull ReadonlyImageCacheSettings getSettings()
    {
        return settings;
    }

    public final boolean isInitialized()
    {
        return initialized;
    }

    /**
     * Initializes the cache by loading each image one at a time and writing out texture space blocks as well as a "sampled" low-res texture for each image
     * As a side effect of this method, the context's state will have back face culling enabled,
     * @throws IOException
     */
    public final void initialize(@NotNull ProgressMonitor monitor) throws IOException, UserCancellationException
    {
        initialize(monitor, false, false);
    }

    public final void initialize(
        @NotNull ProgressMonitor monitor, boolean forceRegenerateSampled, boolean forceRegenerateBlocks)
        throws IOException, UserCancellationException
    {
        // If sample locations exists but the sampled directory does not (i.e. if the cache was cleared)
        // we can determine the sampled cache directory here.
        if (sampledDir == null && sampleLocationsFile.exists())
        {
            determineSampledCacheDirectory(hashSampleLocationsFile());
        }

        if (blocksDir == null)
        {
            determineBlocksCacheDirectory();
            assert blocksDir != null;
        }


        projectCacheDirectory.mkdirs();

        // Make sure backface culling is disabled
        context.getState().disableBackFaceCulling();

        int textureWidth = settings.getTextureWidth();
        int textureHeight = settings.getTextureHeight();
        try (FramebufferObject<ContextType> fbo = context.buildFramebufferObject(textureWidth, textureHeight)
            .addColorAttachment(ColorFormat.RGBA8)
            .createFramebufferObject())
        {
            Collection<Function<CacheableImage, CacheGenerator>> cacheGeneratorFactories = new ArrayList<>(2);

            // Determine which parts of the cache are missing or invalid and must be regenerated.
            // The sampled cache and the block cache can each be regenerated independently.
            // Directory existence alone doesn't guarantee completion (generation could previously have been canceled partway through),
            // so callers can also force regeneration of a component known to be incomplete.
            // If sampleLocations.txt exists but couldn't be read, the cached sampled data can't be trusted
            // (it may correspond to different or incomplete coordinates), so regenerate it.
            if (forceRegenerateSampled || (!initialized && sampleLocationsFile.exists()) || sampledDir == null || !sampledDir.isDirectory())
            {
                // Select new sample locations and derive the (newly-named) sampled cache folder from them.
                selectSampleLocations(fbo);

                if (sampledDir == null)
                {
                    determineSampledCacheDirectory(hashSampleLocationsFile());
                    assert sampledDir != null;
                }

                sampledDir.mkdirs();

                File sampledDirLocal = sampledDir;

                cacheGeneratorFactories.add(image -> new SampledImageGenerator(sampledDirLocal, image));
            }

            if (forceRegenerateBlocks || !blocksDir.isDirectory())
            {
                determineBlocksCacheDirectory();
                blocksDir.mkdirs();
                for (int i = 0; i < settings.getTextureSubdiv(); i++)
                {
                    for (int j = 0; j < settings.getTextureSubdiv(); j++)
                    {
                        getBlockDirectory(i, j).mkdirs();
                    }
                }

                cacheGeneratorFactories.add(image -> imageBlock -> writeBlockImage(image, imageBlock));
            }

            buildCache(fbo, monitor, cacheGeneratorFactories);
        }
    }

    private void selectSampleLocations(@NotNull ReadableFramebuffer<ContextType> fbo) throws IOException
    {
        try (ProgramObject<ContextType> maskProgram = context.getShaderProgramBuilder()
            .addShader(ShaderType.VERTEX, new File("shaders/common/texspace_dynamic.vert"))
            .addShader(ShaderType.FRAGMENT, new File("shaders/common/solid.frag"))
            .createProgram();
             DrawableResource<ContextType> maskDrawable = resources.createDrawable(maskProgram))
        {
            fbo.clearColorBuffer(0, 0.0f, 0.0f, 0.0f, 0.0f);
            maskProgram.setUniform("color", new Vector4(1.0f));
            maskDrawable.draw(fbo);

            // Debugging
            File file = new File(projectCacheDirectory, "debug.png");
            fbo.getTextureReaderForColorAttachment(0).saveToFile("PNG", file);

            int[] mask = fbo.getTextureReaderForColorAttachment(0).readARGB();
            BufferedImage maskImg = BufferedImageBuilder.build()
                .setDataFromArray(mask, settings.getTextureWidth(), settings.getTextureHeight())
                .flipVertical()
                .create();

            SplittableRandom random = getRandom();

            // Somewhat arbitrary heuristic
            int maxAttempts = 3 + settings.getTextureWidth() * settings.getTextureHeight() / (settings.getSampledSize() * settings.getSampledSize());

            // Randomly determine the pixel coordinates in the full resolution texture for each sample
            for (int xSample = 0; xSample < settings.getSampledSize(); xSample++)
            {
                int xRandMin = (int) Math.round((double) settings.getTextureWidth() * (double) xSample / (double) settings.getSampledSize());
                int xRandMax = (int) Math.round((double) settings.getTextureWidth() * (double) (xSample + 1) / (double) settings.getSampledSize());

                for (int ySample = 0; ySample < settings.getSampledSize(); ySample++)
                {
                    int xRand;
                    int yRand;
                    int attempts = 0;

                    do
                    {
                        xRand = random.nextInt(xRandMax - xRandMin) + xRandMin;

                        int yRandMin = (int) Math.round((double) settings.getTextureHeight() * (double) ySample / (double) settings.getSampledSize());
                        int yRandMax = (int) Math.round((double) settings.getTextureHeight() * (double) (ySample + 1) / (double) settings.getSampledSize());
                        yRand = random.nextInt(yRandMax - yRandMin) + yRandMin;
                        attempts++;
                    }
                    while (attempts < maxAttempts && maskImg.getRGB(xRand, yRand) == 0);
                    // keep repeating until the mask indicates a valid pixel, or until too many attempts

                    // Store the pixel coordinates in the 2D array to reference later.
                    sampledPixelCoords[xSample][ySample] = new IntVector2(xRand, yRand);
                }
            }

            writeSampleLocationsToFile();
        }
    }

    private @NotNull SplittableRandom getRandom()
    {
        // The usage name "ImageCache" MUST NOT BE CHANGED or reproducibility will be broken.
        return ProjectRandomFactory.createRandom(resources.getViewSet(), "ImageCache");
    }

    private @NotNull File getSampleLocationsFile()
    {
        return sampleLocationsFile;
    }

    private void writeSampleLocationsToFile() throws IOException
    {
        try (PrintStream out = new PrintStream(sampleLocationsFile, StandardCharsets.UTF_8))
        {
            Arrays.stream(sampledPixelCoords)
                .map(column -> Arrays.stream(column)
                    .map(coords -> String.format("%d,%d", coords.x, coords.y))
                    .collect(Collectors.joining(";")))
                .forEach(out::println);

            if (out.checkError())
            {
                throw new IOException("Failed to write sample locations file");
            }
        }
    }

    private void readSampleLocationsFromFile() throws IOException
    {
        // Sometimes the interrupted flag gets stuck on and needs to be reset or all File IO on the thread will fail.
        if (Thread.interrupted())
        {
            LOG.warn("Thread interrupted", new Throwable("Thread interrupted"));
        }

        try (Scanner scanner = new Scanner(sampleLocationsFile, StandardCharsets.UTF_8))
        {
            scanner.useLocale(Locale.ROOT);

            // Loop over columns
            for (int i = 0; i < settings.getSampledSize(); i++)
            {
                String column = scanner.nextLine();
                String[] coords = column.split(";");
                if (coords.length == settings.getSampledSize())
                {
                    // Loop over rows
                    for (int j = 0; j < coords.length; j++)
                    {
                        // Parse coordinates
                        String[] elements = coords[j].split(",");
                        if (elements.length == 2)
                        {
                            sampledPixelCoords[i][j] = new IntVector2(Integer.parseInt(elements[0]), Integer.parseInt(elements[1]));
                        }
                        else
                        {
                            throw new IOException("Coordinates must consist of exactly two integers");
                        }
                    }
                }
                else
                {
                    throw new IOException("Unexpected number of samples in sample locations file");
                }
            }
        }
    }

    private void buildCache(@NotNull ReadableFramebuffer<ContextType> fbo, @NotNull ProgressMonitor monitor,
                            Collection<Function<CacheableImage, CacheGenerator>> cacheGeneratorFactories)
        throws IOException, UserCancellationException
    {
        LoadOptionsModel loadOptions = new SimpleLoadOptionsModel();
        loadOptions.setColorImagesRequested(true);
        loadOptions.setAlphaRequested(true);
        loadOptions.setCompressionRequested(false);
        loadOptions.setMipmapsRequested(false);
        loadOptions.setDepthImagesRequested(true);

        try (ProgramObject<ContextType> texSpaceProgram = SingleCalibratedImageResource.getShaderProgramBuilder(context, resources.getViewSet(), loadOptions)
            .addShader(ShaderType.VERTEX, new File("shaders/common/texspace_dynamic.vert"))
            .addShader(ShaderType.FRAGMENT, new File("shaders/colorappearance/projtex_single.frag"))
            .createProgram();
             DrawableResource<ContextType> texSpaceDrawable = resources.createDrawable(texSpaceProgram))
        {

            monitor.setMaxProgress(resources.getViewSet().getViewCount());

            // Loop over the images, processing each one at a time
            // Includes both enabled and disabled views which will all be included in the cache.
            int progressCount = 0;
            for (View view : resources.getViewSet().getViews())
            {
                monitor.setProgress(progressCount, MessageFormat.format("{0} ({1}/{2})",
                    view, progressCount + 1, resources.getViewSet().getViewCount()));
                monitor.allowUserCancellation();

                try (SingleCalibratedImageResource<ContextType> imageResource = resources.createSingleImageResource(view, loadOptions))
                {
                    fbo.clearColorBuffer(0, 0.0f, 0.0f, 0.0f, 0.0f);
                    imageResource.setupShaderProgram(texSpaceProgram);
                    texSpaceDrawable.draw(fbo);

                    // Force PNG format for lossless encoding
                    String pngFilename = ImageFinder.getImageFileNameWithExtension(view.getImageFile().getName(), "png");

                    // "Sampled" image to store randomly selected pixels for preliminary optimization at a lower resolution.
                    int sampledSize = settings.getSampledSize();
                    BufferedImage sampled = new BufferedImage(sampledSize, sampledSize, BufferedImage.TYPE_INT_ARGB);

                    CacheableImage cacheableImage = new CacheableImage(
                        settings.getTextureWidth(), settings.getTextureHeight(), sampledSize, sampledPixelCoords, pngFilename);

                    Collection<CacheGenerator> generators = cacheGeneratorFactories.stream()
                        .map(factory -> factory.apply(cacheableImage))
                        .collect(Collectors.toList());

                    int x = 0;
                    int y = 0;

                    // Generate block images
                    // Loop over "columns"
                    for (int i = 0; i < settings.getTextureSubdiv(); i++)
                    {
                        int xNext = settings.getBlockStartX(i + 1);

                        // Loop over "rows"
                        for (int j = 0; j < settings.getTextureSubdiv(); j++)
                        {
                            int yNext = settings.getBlockStartY(j + 1);

                            int width = xNext - x;
                            int height = yNext - y;

                            // Read pixels from the framebuffer
                            int[] block = fbo.getTextureReaderForColorAttachment(0).readARGB(x, y, width, height);
                            BufferedImage blockImage = BufferedImageBuilder.build()
                                .setDataFromArray(block, width, height)
                                .flipVertical()
                                .create();

                            ImageBlock imageBlock = new ImageBlock(i, j, x, y, xNext, yNext, pngFilename, blockImage);

                            for (CacheGenerator generator : generators)
                            {
                                generator.accept(imageBlock);
                            }

                            // Advance to the next row
                            y = yNext;
                        }

                        // Advance to the next column
                        x = xNext;
                        y = 0;
                    }

                    for (CacheGenerator generator : generators)
                    {
                        generator.finish();
                    }
                }

                progressCount++;
            }

            monitor.setProgress(resources.getViewSet().getViewCount(), "All images completed.");
        }
        finally
        {
            // Request that the cache size be updated now that we've added to it.
            // This should affect whether a cleanup prompt is displayed next time Kintsugi opens.
            Global.state().getCacheModel().requestCacheSizeRefresh();
        }
    }

    @FunctionalInterface
    private interface CacheGenerator
    {
        void accept(ImageBlock imageBlock) throws IOException;

        @SuppressWarnings("RedundantThrows")
        default void finish() throws IOException
        {
        }
    }

    private static final class SampledImageGenerator implements CacheGenerator
    {
        private final File sampledDir;
        private final CacheableImage image;
        private final BufferedImage sampled;

        SampledImageGenerator(File sampledDir, CacheableImage image)
        {
            this.sampledDir = sampledDir;
            this.image = image;
            sampled = new BufferedImage(image.sampledSize, image.sampledSize, BufferedImage.TYPE_INT_ARGB);
        }

        @Override
        public void accept(ImageBlock imageBlock)
        {
            // xRand < round(texture width * (xSample + 1) / sampled width)
            // xRand <= texture width * (xSample + 1) / sampled width - 0.5;
            // xSample >= (xRand + 0.5) * sampled width / texture width - 1
            // When i = 0: x = 0, xSampleStart should be 0 [ceil(0.5 * sampled width / texture width) - 1 = 1 - 1]
            // -------
            // xRand >= round(texture width * xSample / sampled width)
            // xRand > texture width * xSample / sampled width - 0.5;
            // xSample < (xRand + 0.5) * sampled width / texture width
            // xRand < xNext, therefore:
            // xSample < (xNext - 0.5) * sampled width / texture width
            // When i = sampled width - 1: xNext = texture width, xSampleEnd should be sampled width
            // [ceil((texture width - 0.5) * sampled width / texture width) = ceil(sampled width - 0.5 * sampled width / textured width)]
            int xSampleStart = (int) Math.ceil((imageBlock.x + 0.5) * (double) image.sampledSize / (double) image.textureWidth) - 1;
            int xSampleEnd = (int) Math.ceil((imageBlock.xNext - 0.5) * (double) image.sampledSize / (double) image.textureWidth);
            int ySampleStart = (int) Math.ceil((imageBlock.y + 0.5) * (double) image.sampledSize / (double) image.textureHeight) - 1;
            int ySampleEnd = (int) Math.ceil((imageBlock.yNext - 0.5) * (double) image.sampledSize / (double) image.textureHeight);

            // Fill in any pixels in the "sampled" image that come from this block,
            // using the pixel coordinates selected randomly earlier.
            for (int xSample = xSampleStart; xSample < xSampleEnd; xSample++)
            {
                for (int ySample = ySampleStart; ySample < ySampleEnd; ySample++)
                {
                    // Copy the randomly selected pixel into the sampled image.
                    IntVector2 coords = image.sampledPixelCoords[xSample][ySample];

                    // due to randomness, no guarantee that all coords are in this block
                    if (coords.x >= imageBlock.x && coords.x < imageBlock.xNext && coords.y >= imageBlock.y && coords.y < imageBlock.yNext)
                    {
                        int width = imageBlock.yNext - imageBlock.y;

                        // Make sure to account for the start of the block to avoid out-of-bounds indices after the first block
                        // Need to flip both the source and destination y-components (since the block image is already flipped,
                        // our coordinates are in non-flipped space, but we ultimately do want the sampled image to also be flipped).
                        sampled.setRGB(xSample, image.sampledSize - ySample - 1,
                            imageBlock.image.getRGB(coords.x - imageBlock.x, width - (coords.y - imageBlock.y) - 1));
                    }
                }
            }
        }

        @Override
        public void finish() throws IOException
        {
            ImageIO.write(sampled, "PNG", new File(sampledDir, image.filename));
        }
    }

    /**
     * Write the block image out to disk
     * @param image
     * @param imageBlock
     * @throws IOException
     */
    private void writeBlockImage(CacheableImage image, ImageBlock imageBlock) throws IOException
    {
        ImageIO.write(imageBlock.image, "PNG", new File(getBlockDirectory(imageBlock.i, imageBlock.j), image.filename));
    }

    public final GraphicsResourcesTextureSpace<ContextType> createSampledResources(@NotNull ProgressMonitor monitor)
        throws IOException, UserCancellationException
    {
        return createWithRetryAfterCacheRebuild(
            () ->
            {
                TextureLoadOptions loadOptions = new TextureLoadOptions();
                loadOptions.setLinearFilteringRequested(false);
                loadOptions.setMipmapsRequested(false);
                loadOptions.setCompressionRequested(false);

                return new GraphicsResourcesTextureSpace<>(resources.getCommonResources(), this::createSampledGeometryTextures,
                    Objects.requireNonNull(sampledDir, "Sampled cache directory is unexpectedly null."),
                    loadOptions, settings.getSampledSize(), settings.getSampledSize(), monitor);
            },
            monitor);
    }

    /**
     * Invokes {@code supplier} up to twice. If the first invocation throws
     * {@link IOException}, the cache is reinitialized once and the supplier
     * is invoked again; the second invocation's exceptions propagate uncaught.
     * @param supplier
     * @param monitor
     * @return
     * @param <T>
     * @throws UserCancellationException
     * @throws IOException
     */
    public final <T> T createWithRetryAfterCacheRebuild(@NotNull CacheDependentSupplier<T> supplier, @NotNull ProgressMonitor monitor)
        throws UserCancellationException, IOException
    {
        try
        {
            return supplier.get();
        }
        catch (IOException e)
        {
            LOG.warn("Possibly incomplete cache; will try to rebuild.", e);

            // Try to reinitialize in case the cache was only partially complete.
            // Force both components to rebuild: directory existence alone doesn't imply the previous
            // generation finished writing every image (it may have been cancelled partway through).
            initialize(new CancellationPassthroughMonitor(monitor), true, true);

            // If initialize() completed without exceptions, then it should theoretically work now.
            // If not, it's probably a problem unrelated to the cache.

            // Attempt again without catching any exceptions.
            return supplier.get();
        }
    }

    @FunctionalInterface
    public interface CacheDependentSupplier<T>
    {
        T get() throws IOException, UserCancellationException;
    }

    /**
     *
     * @return A resource (that itself needs to be closed with no longer needed) which in turn creates resources for specific blocks
     */
    public final @NotNull TextureBlockResourceFactory<ContextType> createBlockResourceFactory()
    {
        return new TextureBlockResourceFactory<>(resources.getCommonResources(), this);
    }

    public static void deleteFitCacheFiles(@NotNull File directory, File @NotNull [] projects) throws IOException
    {
        for (File project : projects)
        {
            LOG.info("Deleting fit cache for {}", project);

            if (!FileHelper.isRealDirectory(project))
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", project.getAbsolutePath()));
            }
            File[] subdirectories = project.listFiles();
            if (subdirectories == null)
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", project.getAbsolutePath()));
            }

            // Debug image now lives at the root for the project's fit cache.
            File debugImg = new File(project, "debug.png");
            if (debugImg.exists())
            {
                FileHelper.safeDeleteFile(debugImg, directory);
            }

            for (File subdirectory : subdirectories)
            {
                if (FileHelper.isRealDirectory(subdirectory))
                {
                    if (subdirectory.getName().toLowerCase(Locale.ROOT).startsWith(SAMPLED_PREFIX))
                    {
                        deleteSampledFitCacheContents(subdirectory, directory);
                    }
                    else // Includes both blocks folders and legacy cache folders which also included sampled.
                    {
                        deleteBlockFitCacheContents(subdirectory, directory);
                    }
                }
                else
                {
                    // No loose files expected
                    throw new NotDirectoryException(String.format("Invalid directory: %s", subdirectory.getAbsolutePath()));
                }
            }

            // Guaranteed to exist barring concurrent filesystem ops, otherwise an exception would have thrown earlier.
            FileHelper.safeDeleteDirectory(project, directory); // Will only work if directory is empty.
        }
    }

    /**
     * Deletes everything inside one project's fit-cache directory: each sampled/blocks folder and
     * the images within it, then the folder itself. Stray loose files (e.g. debug.png) are removed too.
     */
    private static void deleteSampledFitCacheContents(@NotNull File targetDirectory, @NotNull File containingDirectory) throws IOException
    {
        if (!containingDirectory.exists())
        {
            throw new IOException("Containing directory does not exist.");
        }
        else if (!targetDirectory.exists())
        {
            throw new IOException("Cache directory to be deleted does not exist.");
        }
        else
        {
            // Sampled folder should only contain images.
            File[] images = targetDirectory.listFiles();
            if (images == null)
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", targetDirectory.getAbsolutePath()));
            }

            for (File image : images)
            {
                FileHelper.safeDeleteFileWithExtension(image, containingDirectory, ".png");
            }

            // Guaranteed to exist barring concurrent filesystem ops, given guard condition above.
            FileHelper.safeDeleteDirectory(targetDirectory, containingDirectory); // Will only work if directory is empty.
        }
    }

    /**
     * Deletes everything inside one project's fit-cache directory: each sampled/blocks folder and
     * the images within it, then the folder itself. Stray loose files (e.g. debug.png) are removed too.
     */
    private static void deleteBlockFitCacheContents(@NotNull File targetDirectory, @NotNull File containingDirectory) throws IOException
    {
        if (!containingDirectory.exists())
        {
            throw new IOException("Containing directory does not exist.");
        }
        else if (!targetDirectory.exists())
        {
            throw new IOException("Cache directory to be deleted does not exist.");
        }
        else
        {
            // Legacy debug.png (used to be written next to the sampled and blocks folders)
            File debugImg = new File(targetDirectory, "debug.png");
            if (debugImg.exists())
            {
                FileHelper.safeDeleteFile(debugImg, containingDirectory);
            }

            // Legacy caches (before sample locations moved out of the cache and sampled images separated out)
            // also stored sampleLocations.txt at the top level of each resolution folder.
            File sampleLocations = new File(targetDirectory, "sampleLocations.txt");
            if (sampleLocations.exists())
            {
                FileHelper.safeDeleteDirectory(sampleLocations, containingDirectory);
            }

            // Everything left should be chunks folders (including the sampled folder for legacy caches)
            File[] chunks = targetDirectory.listFiles();
            if (chunks == null)
            {
                throw new NotDirectoryException(String.format("Invalid directory: %s", targetDirectory.getAbsolutePath()));
            }

            for (File chunk : chunks)
            {
                if (FileHelper.isRealDirectory(chunk))
                {
                    File[] images = chunk.listFiles();
                    if (images == null)
                    {
                        throw new NotDirectoryException(String.format("Invalid chunk: %s", chunk.getAbsolutePath()));
                    }

                    for (File image : images)
                    {
                        FileHelper.safeDeleteFileWithExtension(image, containingDirectory, ".png");
                    }

                    // Guaranteed to exist barring concurrent filesystem ops, since it just came from an enumeration of files.
                    FileHelper.safeDeleteDirectory(chunk, containingDirectory);
                }
                else
                {
                    throw new NotDirectoryException(String.format("Invalid chunk: %s", chunk.getAbsolutePath()));
                }
            }

            // Guaranteed to exist barring concurrent filesystem ops, given guard condition above.
            FileHelper.safeDeleteDirectory(targetDirectory, containingDirectory); // Will only work if directory is empty.
        }
    }

    private int getHighResIndexForSample(int sampleIndex)
    {
        // Figure out which pixels in the high-res image are being used in the sampled image
        IntVector2 highResCoords = sampledPixelCoords[sampleIndex % settings.getSampledSize()][sampleIndex / settings.getSampledSize()];
        return highResCoords.x + highResCoords.y * settings.getTextureWidth();
    }

    private @NotNull ReadonlyNativeVectorBuffer sampleHighResBuffer(@NotNull ReadonlyNativeVectorBuffer highResBuffer)
    {
        NativeVectorBuffer sampledBuffer = NativeVectorBufferFactory
            .createEmpty(NativeDataType.FLOAT, 3, settings.getSampledSize() * settings.getSampledSize());
        for (int i = 0; i < sampledBuffer.getCount(); i++)
        {
            int highResIndex = getHighResIndexForSample(i);
            sampledBuffer.set(i, 0, highResBuffer.get(highResIndex, 0));
            sampledBuffer.set(i, 1, highResBuffer.get(highResIndex, 1));
            sampledBuffer.set(i, 2, highResBuffer.get(highResIndex, 2));
        }
        return sampledBuffer;
    }

    private @NotNull GeometryTextures<ContextType> createSampledGeometryTextures()
    {
        try(GeometryFramebuffer<ContextType> geomTexturesFullRes =
            resources.getGeometryResources().createGeometryFramebuffer(settings.getTextureWidth(), settings.getTextureHeight()))
        {
            // Use non-rendered since we need to sample on the CPU (where the sample coordinates live) and then pass the data back to the GPU.
            GeometryTextures<ContextType> sampledGeometryTextures =
                GeometryFramebuffer.createEmpty(context, settings.getSampledSize(), settings.getSampledSize());

            // Sample position buffer
            ReadableFramebuffer<ContextType> contextTypeFramebuffer2 = geomTexturesFullRes.getFramebuffer();
            sampledGeometryTextures.getPositionTexture().load(
                sampleHighResBuffer(NativeVectorBufferFactory
                    .createFromFloatArray(4, settings.getTextureWidth() * settings.getTextureHeight(),
                        contextTypeFramebuffer2.getTextureReaderForColorAttachment(0).readFloatingPointRGBA())));

            // Sample normal buffer
            ReadableFramebuffer<ContextType> contextTypeFramebuffer1 = geomTexturesFullRes.getFramebuffer();
            sampledGeometryTextures.getNormalTexture().load(
                sampleHighResBuffer(NativeVectorBufferFactory
                    .createFromFloatArray(4, settings.getTextureWidth() * settings.getTextureHeight(),
                        contextTypeFramebuffer1.getTextureReaderForColorAttachment(1).readFloatingPointRGBA())));

            // Sample tangent buffer
            ReadableFramebuffer<ContextType> contextTypeFramebuffer = geomTexturesFullRes.getFramebuffer();
            sampledGeometryTextures.getTangentTexture().load(
                sampleHighResBuffer(NativeVectorBufferFactory
                    .createFromFloatArray(4, settings.getTextureWidth() * settings.getTextureHeight(),
                        contextTypeFramebuffer.getTextureReaderForColorAttachment(2).readFloatingPointRGBA())));

            return sampledGeometryTextures;
        }
    }

    private static final class ImageBlock
    {
        final int i;
        final int j;
        final BufferedImage image;
        final int x;
        final int y;
        final int xNext;
        final int yNext;

        ImageBlock(int i, int j, int x, int y, int xNext, int yNext, String pngFilename, BufferedImage image)
        {
            this.i = i;
            this.j = j;
            this.image = image;
            this.x = x;
            this.y = y;
            this.xNext = xNext;
            this.yNext = yNext;
        }
    }

    private static class CacheableImage
    {
        final int textureWidth;
        final int textureHeight;
        final int sampledSize;
        final IntVector2[][] sampledPixelCoords;
        final String filename;

        CacheableImage(int textureWidth, int textureHeight, int sampledSize, IntVector2[][] sampledPixelCoords, String filename)
        {
            this.textureWidth = textureWidth;
            this.textureHeight = textureHeight;
            this.sampledSize = sampledSize;
            this.sampledPixelCoords = sampledPixelCoords;
            this.filename = filename;
        }
    }
}
