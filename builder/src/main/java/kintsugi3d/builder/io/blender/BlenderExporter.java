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

package kintsugi3d.builder.io.blender;

import de.javagl.jgltf.impl.v2.TextureInfo;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.texture.StandardTexture;
import kintsugi3d.builder.io.gltf.MaterialExporter;
import kintsugi3d.builder.io.gltf.StandardTextureExport;
import kintsugi3d.builder.util.ApplicationFolders;
import kintsugi3d.util.FileHelper;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class BlenderExporter extends MaterialExporter
{
    private static final Logger LOG = LoggerFactory.getLogger(BlenderExporter.class);
    private static final Path SCRIPT_LOCATION = ApplicationFolders.getAdditionalScriptsDirectory();
    private final boolean cycles;

    public BlenderExporter(boolean cycles)
    {
        this.cycles = cycles;
    }

    @StandardTextureExport(StandardTexture.NORMAL_MAP)
    public void normal(TextureInfo normal)
    {

    }

    @StandardTextureExport(StandardTexture.DIFFUSE_COLOR)
    public void diffuse(TextureInfo diffuse)
    {

    }

    @StandardTextureExport(StandardTexture.SPECULAR_COLOR)
    public void specular(TextureInfo specular)
    {

    }

    @StandardTextureExport(StandardTexture.ROUGHNESS)
    public void roughness(TextureInfo roughness)
    {

    }

    @Override
    protected final void postExport(@NotNull File outputDirectory)
    {
        File model = new File(outputDirectory, getFilename());
        File normal = new File(outputDirectory, getTextureFilename(StandardTexture.NORMAL_MAP.getDetails().name, getTextureFileFormat()));
        File diffuse = new File(outputDirectory, getTextureFilename(StandardTexture.DIFFUSE_COLOR.getDetails().name, getTextureFileFormat()));
        File specular = new File(outputDirectory, getTextureFilename(StandardTexture.SPECULAR_COLOR.getDetails().name, getTextureFileFormat()));
        File roughness = new File(outputDirectory, getTextureFilename(StandardTexture.ROUGHNESS.getDetails().name, getTextureFileFormat()));

        // Command list for the ProcessBuilder
        List<String> command = new ArrayList<>(8);

        // Get blender from settings
        File blenderLocation = new File(Global.state().getSettingsModel().getNotNull("blenderLocation", String.class));
        if (!blenderLocation.exists() || !blenderLocation.canExecute())
        {
            // Delete "corrupt" files
            // A little hacky, but MaterialExporter cannot affect ModelExporter in this method without a serious refactor
            FileHelper.trySafeDeleteFile(model, outputDirectory);
            FileHelper.trySafeDeleteFile(normal, outputDirectory);
            FileHelper.trySafeDeleteFile(diffuse, outputDirectory);
            FileHelper.trySafeDeleteFile(specular, outputDirectory);
            FileHelper.trySafeDeleteFile(roughness, outputDirectory);
            throw new UncheckedIOException(new IOException(
                String.format("Can't find Blender, check Application Settings.  Expected location: %s", blenderLocation)));
        }

        command.add(blenderLocation.getPath());
        command.add("-b");
        command.add("-P");
        command.add(SCRIPT_LOCATION + "/open-blender.py");
        command.add("--");
        command.add("--model");
        command.add(model.getPath());
        command.add("--normal");
        command.add(normal.getPath());
        command.add("--diffuse");
        command.add(diffuse.getPath());
        command.add("--specular");
        command.add(specular.getPath());
        command.add("--roughness");
        command.add(roughness.getPath());

        if (cycles)
        {
            command.add("--use-cycles");
        }

        @SuppressWarnings("UseOfProcessBuilder") ProcessBuilder pb = new ProcessBuilder(command);

        // Change the working directory of the exporter to the output path
        pb.directory(outputDirectory);
        pb.redirectErrorStream(true);
        try
        {
            Process process = pb.start();

            // Initialize a logger for the exporter log output
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            reader.lines().forEachOrdered(LOG::info);

            // If the exporter didn't exit with a 0, an error occurred
            if (process.waitFor() != 0)
            {
                throw new IllegalStateException("Blender export script failed.");
            }
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Couldn't open Blender.", e);
        }
        catch (InterruptedException e)
        {
            LOG.error("Process was interrupted.", e);
        }
    }
}
