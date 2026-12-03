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

package kintsugi3d.builder.core.viewset;

import kintsugi3d.builder.core.metrics.ViewRMSE;
import kintsugi3d.builder.state.settings.DefaultSettings;
import kintsugi3d.builder.state.settings.ReadonlyGeneralSettingsModel;
import kintsugi3d.gl.vecmath.Matrix3;
import kintsugi3d.gl.vecmath.Matrix4;
import kintsugi3d.gl.vecmath.Vector3;
import kintsugi3d.gl.vecmath.Vector4;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ViewSetBuilder
{
    private static final Logger LOG = LoggerFactory.getLogger(ViewSetBuilder.class);

    private final @NotNull ViewSet result;
    private boolean needsClipPlanes = true;

    private Matrix4 cameraPose;
    private int cameraProjectionIndex = 0;
    private int lightIndex = 0;
    private @Nullable File maskFile;
    private final @NotNull Map<Integer, File> maskMap;
    private boolean hasUnsupportedCorrections;

    private int orientationViewIndex = -1;
    private @Nullable String orientationViewName;

    /**
     * Uses root directory as supporting files directory by default
     *
     * @param rootDirectory
     * @param initialCapacity
     */
    ViewSetBuilder(@SuppressWarnings("ParameterNameDiffersFromOverriddenParameter") File rootDirectory, int initialCapacity)
    {
        this(rootDirectory, rootDirectory, initialCapacity);
    }

    ViewSetBuilder(File rootDirectory, @Nullable File supportingFilesDirectory, int initialCapacity)
    {
        result = new ViewSet(initialCapacity);
        result.setRootDirectory(rootDirectory);
        result.setSupportingFilesDirectory(supportingFilesDirectory);

        maskMap = new HashMap<>(initialCapacity);

        // Initialize settings with defaults.
        DefaultSettings.applyProjectDefaults(result.getProjectSettings());
    }

    public @NotNull ViewSetBuilder setCurrentCameraPose(Matrix4 cameraPose)
    {
        this.cameraPose = cameraPose;
        return this;
    }

    public @NotNull ViewSetBuilder setCurrentCameraProjectionIndex(int cameraProjectionIndex)
    {
        this.cameraProjectionIndex = cameraProjectionIndex;
        return this;
    }

    public @NotNull ViewSetBuilder setCurrentLightIndex(int lightIndex)
    {
        this.lightIndex = lightIndex;
        return this;
    }

    public @NotNull ViewSetBuilder setCurrentMaskFile(File maskFile)
    {
        this.maskFile = maskFile;
        return this;
    }

    /**
     * Image file is required to commit to ensure that no view has a null image file.
     * @param imageFile
     */
    public @NotNull ViewSetBuilder commitCurrentView(@NotNull File imageFile)
    {
        commitCurrentView(imageFile, true);
        return this;
    }

    /**
     * Image file is required to commit to ensure that no view has a null image file.
     * @param imageFile
     */
    public @NotNull ViewSetBuilder commitCurrentViewAsDisabled(@NotNull File imageFile)
    {
        commitCurrentView(imageFile, false);
        return this;
    }

    private void commitCurrentView(@NotNull File imageFile, boolean enabled)
    {
        if (maskFile == null)
        {
            // We haven't committed this view yet, so size of the view set data will just be the current index.
            maskFile = maskMap.get(result.getGPUBufferSize());
        }

        View currentView = new View(cameraPose, cameraPose.quickInverse(0.002f),
            cameraProjectionIndex, lightIndex, result.getGPUBufferSize(),
            imageFile, maskFile, new ViewRMSE(), result);
        currentView.setEnabled(enabled);
        result.addView(currentView);

        // Reset maskFile to null for the next camera pose.
        maskFile = null;
    }

    public @NotNull ViewSetBuilder removeViewsByImageFilename(@NotNull Iterable<File> disabledImageFiles)
    {
        for (File f : disabledImageFiles)
        {
            result.removeViewByImageFilename(f);
        }

        // Reassign view indices for smaller data set.
        result.optimizeGPUIndexing();

        return this;
    }

    public @NotNull ViewSetBuilder addCameraProjection(Projection projection)
    {
        result.addCameraProjection(projection);
        return this;
    }

    public int getNextCameraProjectionIndex()
    {
        return result.getCameraProjectionCount();
    }

    public @NotNull ViewSetBuilder addLight(Vector3 position, Vector3 intensity)
    {
        result.addLight(position, intensity);
        return this;
    }

    public @NotNull ViewSetBuilder setUUID(UUID uuid)
    {
        result.setUUID(uuid);
        return this;
    }

    public @NotNull ViewSetBuilder setRecommendedClipPlanes(float near, float far)
    {
        result.setRecommmendedClipPlanes(near, far);
        needsClipPlanes = false;
        return this;
    }

    public @NotNull ViewSetBuilder setTonemapping(double @NotNull [] linearLuminanceValues, byte @NotNull [] encodedLuminanceValues)
    {
        result.setLuminanceEncoding(linearLuminanceValues, encodedLuminanceValues);
        return this;
    }

    /**
     * Sets the geometry file associated with this view set.
     *
     * @param geometryFile The geometry file.
     */
    public @NotNull ViewSetBuilder setGeometryFile(File geometryFile)
    {
        result.setGeometryFile(geometryFile);
        return this;
    }

    /**
     * Sets the name of the geometry file associated with this view set relative to the root directory.
     *
     * @param geometryFileName The name of the geometry file.
     */
    public @NotNull ViewSetBuilder setGeometryFileName(@Nullable String geometryFileName)
    {
        result.setGeometryFile(
            geometryFileName == null ? null : result.getRootDirectory().toPath().toAbsolutePath().resolve(geometryFileName).toFile());
        return this;
    }

    /**
     * Sets the full res image directory associated with this view set.
     *
     * @param fullResImageDirectory The full res image directory.
     */
    public @NotNull ViewSetBuilder setFullResImageDirectory(File fullResImageDirectory)
    {
        result.setFullResImageDirectory(fullResImageDirectory);
        return this;
    }

    /**
     * Sets the name of the full res image directory associated with this view set relative to the root directory.
     *
     * @param relativePath The path to the full res images.
     */
    public @NotNull ViewSetBuilder setRelativeFullResImagePathName(@NotNull String relativePath)
    {
        result.setRelativeFullResImagePathName(relativePath);
        return this;
    }

    /**
     * Sets the relative file path of the supporting files (i.e. texture fit results) associated with this view set.
     *
     * @param relativePath The file path of the supporting files directory.
     */
    public @NotNull ViewSetBuilder setRelativeSupportingFilesPathName(@NotNull String relativePath)
    {
        result.setSupportingFilesDirectory(result.getRootDirectory().toPath().toAbsolutePath().resolve(relativePath).toFile());
        return this;
    }

    public @NotNull ViewSetBuilder setRelativePreviewImagePathName(@NotNull String relativePath)
    {
        result.setRelativePreviewImagePathName(relativePath);
        return this;
    }

    /**
     * Sets the name of the masks directory associated with this view set relative to the root directory.
     *
     * @param relativePath The path to the mask images.
     */
    public @NotNull ViewSetBuilder setRelativeMasksPathName(@NotNull String relativePath)
    {
        result.setRelativeMasksPathName(relativePath);

        File masksDirectory = result.getMasksDirectory();
        if (masksDirectory != null && !masksDirectory.exists())
        {
            // Fallback for older projects where masks were stored as absolute path.
            File pathAsAbsoluteFile = new File(relativePath);
            if (pathAsAbsoluteFile.exists())
            {
                result.setMasksDirectory(pathAsAbsoluteFile);
            }
        }

        return this;
    }

    public @NotNull ViewSetBuilder setPreviewImageDirectory(File directory)
    {
        result.setPreviewImageDirectory(directory);
        return this;
    }

    public @NotNull ViewSetBuilder setOrientationViewByIndex(int viewIndex)
    {
        // Defer application until all views have been loaded.
        orientationViewIndex = viewIndex;
        orientationViewName = null;
        return this;
    }

    public @NotNull ViewSetBuilder setOrientationViewByName(@Nullable String viewName)
    {
        // Defer application until all views have been loaded.
        orientationViewName = viewName;
        orientationViewIndex = -1;
        return this;
    }

    public @NotNull ViewSetBuilder setOrientationViewRotation(double rotation)
    {
        result.setOrientationViewRotationDegrees(rotation);
        return this;
    }

    public @NotNull ViewSetBuilder setOrientationMatrix(Matrix3 matrix)
    {
        result.setOrientationMatrix(matrix);
        return this;
    }

    public @NotNull ViewSetBuilder setObjectTranslation(Vector3 objectTranslation)
    {
        result.setObjectTranslation(objectTranslation);
        return this;
    }

    public @NotNull ViewSetBuilder setObjectScale(float objectScale)
    {
        result.setObjectScale(objectScale);
        return this;
    }

    public @NotNull ViewSetBuilder setMasksDirectory(@Nullable File file)
    {
        result.setMasksDirectory(file);
        return this;
    }

    public @NotNull ViewSetBuilder addMask(int camId, @NotNull String imgFilename)
    {
        maskMap.put(camId, new File(imgFilename));
        return this;
    }

    public @NotNull ViewSetBuilder applySettings(ReadonlyGeneralSettingsModel settings)
    {
        result.getProjectSettings().copyAllFrom(settings);
        return this;
    }

    public @NotNull ViewSetBuilder addResourceFiles(@NotNull Map<String, File> resourceMap)
    {
        result.putResources(resourceMap);
        return this;
    }

    public @NotNull ViewSetBuilder setHasUnsupportedCorrections(boolean hasUnsupportedCorrections)
    {
        this.hasUnsupportedCorrections = hasUnsupportedCorrections;
        return this;
    }

    public @NotNull ViewSet finish()
    {
        // Sorted by GPU index, which should be the order the views were added.
        List<View> views = result.getViewsSorted();

        if (orientationViewName != null)
        {
            result.setOrientationViewByName(orientationViewName);
        }
        else if (orientationViewIndex >= 0)
        {
            result.setOrientationView(views.get(orientationViewIndex));
        }
        else
        {
            result.setOrientationView(null);
        }

        if (needsClipPlanes)
        {
            float farPlane = findFarPlane(views);
            result.setRecommmendedClipPlanes(farPlane / 32.0f, farPlane);
            LOG.debug("Near and far planes: {}, {}", result.getRecommendedNearPlane(), result.getRecommendedFarPlane());
        }

        // Fill with default lights if not specified
        int maxLightIndex = views.stream().mapToInt(View::getLightIndex).max().orElse(1);
        for (int i = getNextLightIndex(); i <= maxLightIndex; i = getNextLightIndex())
        {
            result.addLight(Vector3.ZERO, Vector3.ZERO);
        }

        if (result.getGeometryFile() == null && result.getRootDirectory() != null)
        {
            setGeometryFileName("manifold.obj"); // Used by some really old datasets
        }

        if (result.getSupportingFilesDirectory() != null)
        {
            // Make sure the supporting files directory exists
            result.getSupportingFilesDirectory().mkdirs();
        }

        result.setHasUnsupportedCorrections(hasUnsupportedCorrections);

        return result;
    }

    private int getNextLightIndex()
    {
        return result.getLightCount();
    }

    /**
     * A subroutine for guessing an appropriate far plane from an Agisoft PhotoScan/Metashape XML file.
     * Assumes that the object must lie between all of the cameras in the file.
     *
     * @param viewSetDataList The list of camera data.
     * @return A far plane estimate.
     */
    private static float findFarPlane(@NotNull Iterable<View> viewSetDataList)
    {
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        float maxZ = Float.NEGATIVE_INFINITY;

        for (View view : viewSetDataList)
        {
            Vector4 position = view.getCameraPoseInverse().getColumn(3);
            minX = Math.min(minX, position.x);
            minY = Math.min(minY, position.y);
            minZ = Math.min(minZ, position.z);
            maxX = Math.max(maxX, position.x);
            maxY = Math.max(maxY, position.y);
            maxZ = Math.max(maxZ, position.z);
        }

        // Corner-to-corner
        float dX = maxX - minX;
        float dY = maxY - minY;
        float dZ = maxZ - minZ;
        return (float) Math.sqrt(dX * dX + dY * dY + dZ * dZ);

        // Longest Side approach
//        return Math.max(Math.max(maxX - minX, maxY - minY), maxZ - minZ);
    }
}
