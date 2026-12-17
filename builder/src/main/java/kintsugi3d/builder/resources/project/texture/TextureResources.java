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

package kintsugi3d.builder.resources.project.texture;

import kintsugi3d.builder.core.texture.StandardTexture;
import kintsugi3d.builder.core.texture.TextureInfo;
import kintsugi3d.builder.fit.decomposition.BasisMaterialInfo;
import kintsugi3d.builder.fit.decomposition.BasisWeightResources;
import kintsugi3d.builder.fit.decomposition.MutableBasisResources;
import kintsugi3d.builder.util.events.MappedChange;
import kintsugi3d.builder.util.events.Observable;
import kintsugi3d.gl.core.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

public interface TextureResources<ContextType extends Context<ContextType>>
    extends Blittable<ReadonlyTextureResources<ContextType>>, ReadonlyTextureResources<ContextType>, TextureSet<ContextType>, ManagedResource
{
    int WEIGHTS_PER_CHANNEL_PACKED_IMAGE = 4;

    void disableBasisMaterials(Collection<String> materialNames);

    void enableBasisMaterials(Collection<String> materialNames);

    void toggleBasisMaterial(String materialName);

    /**
     * Deletes one of the basis materials.
     * This will cause the basis materials, weight maps, and thumbnail images to be automatically re-saved
     * to the project's supporting files directory.
      * @param materialName
     */
    void deleteBasisMaterial(String materialName);

    /**
     * Refreshes a texture specified by key using the default location for the given texture.
     * @param key The TextureDetails used to choose which texture to refresh.
     * @param parentDirectory
     * @throws IOException
     */
    void replaceTextureWithDefaultFile(@NotNull TextureInfo key, @NotNull File parentDirectory)
        throws IOException;

    /**
     * Replaces a texture by key with a specific file.  This typically triggers saving the texture to disk.
     * @param key
     * @param newTextureFile
     * @param errorCallback A callback that will be called if an error occurs during the replacement (i.e. saving texture to disk)
     * @throws IOException
     */
    void replaceTextureWithSpecificFile(@NotNull TextureInfo key, @NotNull File newTextureFile, @NotNull Consumer<Throwable> errorCallback)
        throws IOException;

    /**
     * Refreshes a weightmap specified by its associated basis material using the default location for the given texture.
     * @param material The basis material associated with the texture to refresh.
     * @param parentDirectory
     * @throws IOException
     */
    void replaceWeightMapWithDefaultFile(@NotNull BasisMaterialInfo material, @NotNull File parentDirectory)
        throws IOException;

    /**
     * Replaces a weightmap specified by its associated basis material with a specific file.  This typically triggers saving the texture to disk.
     * @param material The basis material associated with the texture to refresh.
     * @param newTextureFile
     * @param errorCallback A callback that will be called if an error occurs during the replacement (i.e. saving weightmap to disk)
     * @throws IOException
     */
    void replaceWeightMapWithSpecificFile(@NotNull BasisMaterialInfo material, @NotNull File newTextureFile, @NotNull Consumer<Throwable> errorCallback)
        throws IOException;

    /**
     * Refreshes all textures (including weightmaps) using the default location for each texture.
     * @param parentDirectory
     * @throws IOException
     */
    void replaceAllTexturesWithDefaultFiles(@NotNull File parentDirectory) throws IOException;

    void setBasisObservable(Observable<MappedChange<String, BasisMaterialInfo>> basisObservable);

    void setTexturesObservable(Observable<MappedChange<String, TextureInfo>> texturesObservable);

    static @NotNull String getTextureFilename(@NotNull StandardTexture tex, @NotNull String format)
    {
        return getTextureFilename(tex.getDetails().name, format);
    }

    static @NotNull String getTextureFilename(@NotNull StandardTexture tex, @NotNull String format, String filenamePrefix)
    {
        return getTextureFilename(tex.getDetails().name, format, filenamePrefix);
    }

    static @NotNull String getTextureFilename(String texName, @NotNull String format)
    {
        return getTextureFilename(texName, format, "");
    }

    static @NotNull String getTextureFilename(String texName)
    {
        return getTextureFilename(texName, "PNG");
    }

    static @NotNull String getTextureFilename(String texName, @NotNull String format, String filenamePrefix)
    {
        return String.format("%s%s.%s", filenamePrefix, texName, format.toLowerCase(Locale.ROOT));
    }

    static @NotNull String getPackedWeightMapFilename(int index, @NotNull String format, String filenamePrefix)
    {
        return getTextureFilename(getPackedWeightMapName(index), format, filenamePrefix);
    }

    static @NotNull String getPackedWeightMapFilename(int index, @NotNull String format)
    {
        return getPackedWeightMapFilename(index, format, "");
    }

    static @NotNull String getPackedWeightMapFilename(int index)
    {
        return getPackedWeightMapFilename(index, "PNG");
    }

    static @NotNull String getPackedWeightMapName(int index)
    {
        int scaledWeightMapIndex = index * WEIGHTS_PER_CHANNEL_PACKED_IMAGE;
        return String.format("weights%02d%02d", scaledWeightMapIndex, scaledWeightMapIndex + (WEIGHTS_PER_CHANNEL_PACKED_IMAGE - 1));
    }

    static @NotNull File getTextureFile(@NotNull StandardTexture t, File directory)
    {
        return getTextureFile(t.getDetails().name, directory);
    }

    static @NotNull File getTextureFile(String texName, File directory)
    {
        return new File(directory, getTextureFilename(texName));
    }

    static <ContextType extends Context<ContextType>>
    @Nullable Texture2D<ContextType> loadTexture(String texName, File directory, @NotNull ContextType context) throws IOException
    {
        // Load texture file
        File textureFile = getTextureFile(texName, directory);

        if (textureFile.exists())
        {
            return context.getTextureFactory()
                .build2DColorTextureFromFile(textureFile, true)
                .setLinearFilteringEnabled(true)
                .createTexture();
        }
        else
        {
            return null;
        }
    }

    static <ContextType extends Context<ContextType>>
    @Nullable Texture2D<ContextType> loadTexture(@NotNull StandardTexture tex, File directory, @NotNull ContextType context) throws IOException
    {
        return loadTexture(tex.getDetails().name, directory, context);
    }

    default @Nullable Texture2D<ContextType> loadTexture(String texName, File directory) throws IOException
    {
        return loadTexture(texName, directory, getContext());
    }

    default @Nullable Texture2D<ContextType> loadTexture(@NotNull StandardTexture tex, File directory) throws IOException
    {
        return loadTexture(tex.getDetails().name, directory, getContext());
    }

    static <ContextType extends Context<ContextType>> @NotNull TextureResources<ContextType> makeNull(@NotNull ContextType context)
    {
        return new TextureResources<>()
        {
            @Override
            public @NotNull ContextType getContext()
            {
                return context;
            }

            @Override
            public int getWidth()
            {
                return 0;
            }

            @Override
            public int getHeight()
            {
                return 0;
            }

            @Override
            public @NotNull Map<TextureInfo, Texture2D<ContextType>> getTextures()
            {
                return Map.of();
            }

            @Override
            public @Nullable MutableBasisResources<ContextType> getBasisResources()
            {
                return null;
            }

            @Override
            public @Nullable BasisWeightResources<ContextType> getBasisWeightResources()
            {
                return null;
            }

            @Override
            public String sanitizeTextureName(CharSequence name)
            {
                throw new UnsupportedOperationException();
            }

            @Override
            public void close()
            {
            }

            /**
             * Copies pixels from part of a blittable to another.  The copying operation will be start at (x, y) within
             * this blittable, and resize if the requested source and destination rectangles are not the same size.
             *
             * @param destX           The left edge of the rectangle to copy into within this blittable.
             * @param destY           The bottom edge of the rectangle to copy into within this blittable.
             * @param destWidth       The width of the rectangle to copy at the destination resolution.
             * @param destHeight      The height of the rectangle to copy at the destination resolution.
             * @param readSource      The blittable source to copy from.
             * @param srcX            The left edge of the rectangle to copy from within the source.
             * @param srcY            The bottom edge of the rectangle to copy from within the source.
             * @param srcWidth        The width of the rectangle to copy at the source resolution.
             * @param srcHeight       The height of the rectangle to copy at the source resolution.
             * @param linearFiltering Whether or not to use linear filtering if the dimensions of the source and destination are not the same.
             */
            @Override
            public void blitCroppedAndScaled(
                int destX, int destY, int destWidth, int destHeight,
                @NotNull ReadonlyTextureResources<ContextType> readSource, int srcX, int srcY, int srcWidth, int srcHeight,
                boolean linearFiltering)
            {
                // Do nothing
            }

            @Override
            public void setupShaderProgram(Program<ContextType> program)
            {
            }

            @Override
            public void saveTexture(String texName, String format, File outputDirectory, String filenameOverride)
            {
            }

            @Override
            public void savePackedWeightMaps(String format, File outputDirectory, String filenamePrefix)
            {
            }

            @Override
            public void saveUnpackedWeightMaps(String format, File outputDirectory, String filenamePrefix)
            {
            }

            @Override
            public void saveUnpackedWeightMaps(String format, File outputDirectory)
            {
            }

            @Override
            public void saveBasisFunctions(File outputDirectory, String filenameOverride)
            {
            }

            @Override
            public void replaceTextureWithSpecificFile(
                @NotNull TextureInfo key, @NotNull File newTextureFile, @NotNull Consumer<Throwable> errorCallback)
            {
            }

            @Override
            public void replaceTextureWithDefaultFile(@NotNull TextureInfo key, @NotNull File parentDirectory)
            {
            }

            @Override
            public void replaceWeightMapWithDefaultFile(@NotNull BasisMaterialInfo material, @NotNull File parentDirectory)
            {
            }

            @Override
            public void replaceWeightMapWithSpecificFile(
                @NotNull BasisMaterialInfo material, @NotNull File newTextureFile, @NotNull Consumer<Throwable> errorCallback)
            {
            }

            @Override
            public void replaceAllTexturesWithDefaultFiles(@NotNull File parentDirectory)
            {
            }


            @Override
            public void toggleBasisMaterial(String materialName)
            {
            }

            @Override
            public void disableBasisMaterials(Collection<String> materialNames)
            {
            }

            @Override
            public void enableBasisMaterials(Collection<String> materialNames)
            {
            }

            @Override
            public void deleteBasisMaterial(String materialName)
            {
            }

            @Override
            public void setBasisObservable(Observable<MappedChange<String, BasisMaterialInfo>> basisObservable)
            {
            }

            @Override
            public void setTexturesObservable(Observable<MappedChange<String, TextureInfo>> texturesObservable)
            {
            }
        };
    }
}
