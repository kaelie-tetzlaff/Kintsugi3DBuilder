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

package kintsugi3d.builder.util;

import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.core.viewset.ReadonlyViewSet;
import kintsugi3d.util.FileHelper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@SuppressWarnings("UseOfProcessBuilder")
public final class Kintsugi3DViewerLauncher
{
    private static final Pattern REGISTRY_PATTERN = Pattern.compile("^\\s*Install_Dir\\s+REG_SZ\\s+(.*)$");
    private static final Pattern KINTSUGI_3D_VIEWER = Pattern.compile("^Kintsugi\\s?3D\\s?Viewer((.exe)|(.app))?$");

    private Kintsugi3DViewerLauncher()
    {
    }

    /**
     * Attempts to find the executable location of an installed instance of Kintsugi 3D Viewer
     * Searches first in the PATH env variable, then the registry (Windows only), then by relative path
     * @return File to the viewer executable, if found
     */
    private static @Nullable File getViewerExecutableLocation()
    {
        File executable = getFromPath();

        if (executable == null)
        {
            try
            {
                executable = getFromRegistry();
            }
            catch (IOException | InterruptedException ignored)
            {
            }
        }

        if (executable == null)
        {
            executable = getExecFromDirectory(new File("."));
        }

        if (executable == null)
        {
            // Try Applications directory on MacOS.
            executable = getExecFromDirectory(new File("/Applications"));
        }

        if (executable == null)
        {
            // Try the same folder as Builder on MacOS.
            executable = getExecFromDirectory(new File("../../.."));
        }

        return executable;
    }

    private static @Nullable File getFromPath()
    {
        @SuppressWarnings("CallToSystemGetenv") String path = System.getenv("PATH");

        if (path != null)
        {
            return Arrays.stream(path.split(Pattern.quote(File.pathSeparator)))
                .map(File::new)
                .map(Kintsugi3DViewerLauncher::getExecFromDirectory)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        }

        return null;
    }

    private static @Nullable File getFromRegistry() throws IOException, InterruptedException
    {
        if (OperatingSystem.getCurrentOS() != OperatingSystem.WINDOWS)
        {
            return null;
        }

        ProcessBuilder builder = new ProcessBuilder("reg", "query",
                "HKEY_LOCAL_MACHINE\\SOFTWARE\\Kintsugi3DViewer");
        Process reg = builder.start();

        Optional<@NotNull String> viewerLocation;
        try (BufferedReader output =
                 new BufferedReader(new InputStreamReader(reg.getInputStream(), StandardCharsets.UTF_8)))
        {
            viewerLocation = output.lines()
                .map(REGISTRY_PATTERN::matcher)
                .filter(Matcher::matches)
                .map(match -> match.group(1))
                .findFirst();
        }

        reg.waitFor();

        if (viewerLocation.isPresent())
        {
            // Use less aggressive trim() to behave consistently on file paths with Unicode characters regardless of locale.
            File directory = new File(viewerLocation.get().trim());

            if (directory.exists() && directory.isDirectory())
            {
                return getExecFromDirectory(directory);
            }
        }

        return null;
    }

    private static @Nullable File getExecFromDirectory(@NotNull File dir)
    {
        // Match "Kintsugi3DViewer", "Kintsugi3DViewer.exe" and "Kintsugi3DViewer.app"
        File[] foundFiles = FileHelper.tryListNonJunkFiles(dir, file -> KINTSUGI_3D_VIEWER.matcher(file.getName()).matches());
        if (foundFiles != null && foundFiles.length > 0)
        {
            return foundFiles[0];
        }

        return null;
    }

    /**
     * Launches a new instance of Kintsugi 3D Viewer with no model
     * @throws IOException Unknown Error
     * @throws IllegalStateException Kintsugi 3D Viewer is not installed or not found
     */
    public static void launchViewer() throws IOException
    {
        ReadonlyViewSet viewSet = Global.io().getLoadedViewSetOrNull();
        launchViewer(viewSet == null ? null : new File(viewSet.getSupportingFilesDirectory(), "model.glb"));
    }

    /**
     * Launches a new instance of Kintsugi 3D Viewer with the given glb or gltf file as a parameter to open
     * @param modelFile Path to the model file
     * @throws IOException Unknown error
     * @throws IllegalStateException Kintsugi 3D Viewer is not installed or not found
     */
    public static void launchViewer(@Nullable File modelFile) throws IOException
    {
        File executable = getViewerExecutableLocation();
        if (executable == null)
        {
            throw new IllegalStateException("Kintsugi 3D Viewer is not installed, or the executable could not be found");
        }

        String parameter = "";
        if (modelFile != null)
        {
            parameter = modelFile.getAbsolutePath();
        }

        if (OperatingSystem.getCurrentOS() == OperatingSystem.MACOS)
        {
            ProcessBuilder pb = new ProcessBuilder("open", "-a", executable.getAbsolutePath(), parameter);
            pb.start();
        }
        else // Windows
        {
            ProcessBuilder pb = new ProcessBuilder(executable.getAbsolutePath(), parameter);
            pb.start();
        }
    }
}
