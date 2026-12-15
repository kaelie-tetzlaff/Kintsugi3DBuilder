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

package kintsugi3d.builder.io.usdz;

import de.javagl.jgltf.impl.v2.TextureInfo;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.texture.StandardTexture;
import kintsugi3d.builder.io.gltf.MaterialExporter;
import kintsugi3d.builder.io.gltf.StandardTextureExport;
import kintsugi3d.builder.util.ApplicationFolders;
import kintsugi3d.builder.util.OperatingSystem;
import kintsugi3d.util.FileHelper;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public abstract class USDZExporter extends MaterialExporter
{
    private static final Logger LOG = LoggerFactory.getLogger(USDZExporter.class);
    private static final Path BIN_LOCATION = ApplicationFolders.getAdditionalBinDirectory();

    private File modelOutputDirectory;

    @SuppressWarnings("NoopMethodInAbstractClass")
    @StandardTextureExport(StandardTexture.NORMAL_MAP)
    public void normal(TextureInfo normal)
    {
    }

    @SuppressWarnings("NoopMethodInAbstractClass")
    @StandardTextureExport(StandardTexture.ROUGHNESS)
    public void roughness(TextureInfo roughness)
    {
    }

    @SuppressWarnings("NoopMethodInAbstractClass")
    @StandardTextureExport(StandardTexture.OCCLUSION)
    public void occlusion(TextureInfo occlusion)
    {
    }

    protected abstract void addCommands(File outputDirectory, List<String> commandList);

    @Override
    protected final void postExport(@NotNull File outputDirectory)
    {
        // Command list for the ProcessBuilder
        List<String> command = new ArrayList<>(8);

        // Get the wildcarded application name for the exporter
        String glob;
        switch (OperatingSystem.getCurrentOS())
        {
            case WINDOWS:
                glob = "usdz-exporter*windows.exe";
                break;

            case MACOS:
                glob = "usdz-exporter*macos";
                break;

            case UNIX:
                glob = "usdz-exporter*linux";
                break;

            default:
                throw new UnsupportedOperationException(String.format("OS environment not supported: %s", OperatingSystem.getCurrentOS()));
        }

        // Attempt to realize path for the exporter application
        try (DirectoryStream<Path> stream = FileHelper.newNonJunkDirectoryStream(BIN_LOCATION, glob))
        {
            Path path = stream.iterator().next();

            if (Files.exists(path))
            {
                command.add(path.toString());
            }
            else
            {
                throw new UncheckedIOException(new IOException(String.format("Could not find USDZ exporter binary: %s", path)));
            }

        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }

        command.add("--model");
        command.add(getFilename());
        command.add("--format");
        command.add(getTextureFileFormat());
        command.add("--normal");
        command.add(getTextureFilePath(outputDirectory, StandardTexture.NORMAL_MAP.getDetails().name));
        command.add("--roughness");
        command.add(getTextureFilePath(outputDirectory, StandardTexture.ROUGHNESS.getDetails().name));
        command.add("--occlusion");
        command.add(getTextureFilePath(outputDirectory, StandardTexture.OCCLUSION.getDetails().name));
        // Add inheritance specified commands
        addCommands(outputDirectory, command);

        LOG.info("USDZ export command: {}", String.join(" ", command));

        @SuppressWarnings("UseOfProcessBuilder") ProcessBuilder pb = new ProcessBuilder(command);

        // Change the working directory of the exporter to the model's output path
        pb.directory(modelOutputDirectory);
        pb.redirectErrorStream(true);
        try
        {
            Process process = pb.start();

            // Initialize a logger for the exporter log output
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            reader.lines().forEachOrdered(LOG::info);

            // If the exporter didn't exit with a 0, an error occurred
            int errorCode = process.waitFor();
            if (errorCode != 0)
            {
                throw new IllegalStateException(String.format("An error occurred while exporting USDZ.  Error code: %d", errorCode));
            }
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Couldn't open the USDZ exporter.", e);
        }
        catch (InterruptedException e)
        {
            LOG.error("Process was interrupted.", e);
            return;
        }

        // Cleanup temp files
        try
        {
            for (kintsugi3d.builder.core.texture.TextureInfo texture : getTextureResources().getTextures().keySet())
            {
                String textureName = texture.name;
                if (textureName != null)
                {
                    File textureFile = new File(outputDirectory, getTextureFilename(textureName, getTextureFileFormat()));
                    if (textureFile.exists())
                    {
                        FileHelper.safeDeleteFileWithExtension(
                            textureFile, outputDirectory, String.format(".%s", getTextureFileFormat().toLowerCase(Locale.ROOT)));
                    }
                }
            }
        }
        catch (IOException e)
        {
            LOG.error("Couldn't cleanup temp files", e);
        }
    }

    protected final @NotNull String getTextureFilePath(@NotNull File outputDirectory, String textureName)
    {
        return new File(outputDirectory, getTextureFilename(textureName, getTextureFileFormat())).getPath();
    }

    // Grab the output directory and redirect the save to a temporary directory
    @Override
    public final @NotNull File redirectOutputDirectory(File outputDirectory)
    {
        modelOutputDirectory = outputDirectory;
        return new File(Global.io().getLoadedViewSet().getSupportingFilesDirectory(), "temp");
    }
}