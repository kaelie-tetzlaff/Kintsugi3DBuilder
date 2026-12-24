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

import kintsugi3d.builder.core.viewset.*;
import kintsugi3d.builder.state.settings.DefaultSettings;
import kintsugi3d.builder.state.settings.GeneralSettingsModel;
import kintsugi3d.builder.state.settings.SimpleGeneralSettingsModel;
import kintsugi3d.builder.util.NumberHelper;
import kintsugi3d.gl.vecmath.Matrix3;
import kintsugi3d.gl.vecmath.Matrix4;
import kintsugi3d.gl.vecmath.Vector3;
import kintsugi3d.gl.vecmath.Vector4;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Handles loading view sets from the VSET text file format
 */
public final class ViewSetReaderFromVSET implements ViewSetReader
{
    private static final Logger LOG = LoggerFactory.getLogger(ViewSetReaderFromVSET.class);

    private static final ViewSetReaderFromVSET INSTANCE = new ViewSetReaderFromVSET();

    private static final Pattern WHITESPACE = Pattern.compile("\\p{javaWhitespace}+");

    public static ViewSetReaderFromVSET getInstance()
    {
        return INSTANCE;
    }

    private ViewSetReaderFromVSET()
    {
    }

    /**
     * Loads a view set from an input file.
     * The root directory and the supporting files directory will be set as specified.
     * The supporting files directory may be overridden by a directory specified in the file.
     * @param stream The file to load
     * @return The view set
     * @throws IOException If I/O errors occur while reading the file.
     */
    @Override
    public @NotNull ViewSetBuilder readFromStream(@NotNull InputStream stream, @NotNull ViewSetDirectories directories)
    {
        File root = directories.getProjectRoot();
        File supportingFilesDirectory = directories.getSupportingFilesDirectory();
        boolean needsUndistort = directories.doesFullResImagesNeedUndistort();

        ViewSetBuilder builder = ViewSet.getBuilder(root, supportingFilesDirectory, 128);

        // Set default full res image directory in case it's not specified in the VSET file (could also be null).
        builder.setFullResImageDirectory(directories.getFullResImageDirectory());

        List<Double> linearLuminanceList = new ArrayList<>(8);
        List<Byte> encodedLuminanceList = new ArrayList<>(8);

        GeneralSettingsModel settings = new SimpleGeneralSettingsModel();
        DefaultSettings.applyProjectDefaults(settings);
        Map<String, File> resourceMap = new HashMap<>(32);

        try(Scanner scanner = new Scanner(stream, StandardCharsets.UTF_8))
        {
            scanner.useLocale(Locale.ROOT);
            
            List<Matrix4> unorderedCameraPoseList = new ArrayList<>(128);

            while (scanner.hasNext())
            {
                String id = scanner.next();
                switch(id)
                {
                    case "U":
                        // Use more aggressive strip() for maximal likelihood of parse success
                        builder.setUUID(UUID.fromString(scanner.nextLine().strip()));
                        break;
                    case "c":
                    {
                        builder.setRecommendedClipPlanes(scanner.nextFloat(), scanner.nextFloat());
                        scanner.nextLine();
                        break;
                    }
                    case "O":
                    {
                        builder.setOrientationViewByIndex(scanner.nextInt());
                        scanner.nextLine();
                        break;
                    }
                    case "r":
                        builder.setOrientationViewRotation(scanner.nextFloat());
                        scanner.nextLine();
                        break;
                    case "os":
                    {
                        builder.setObjectScale(scanner.nextFloat());
                        scanner.nextLine();
                        break;
                    }
                    case "ot":
                    {
                        float x = scanner.nextFloat();
                        float y = scanner.nextFloat();
                        float z = scanner.nextFloat();

                        builder.setObjectTranslation(new Vector3(x, y, z));
                        scanner.nextLine();
                        break;
                    }
                    case "or":
                    {
                        Matrix3 orientation = Matrix3.fromRows(
                            new Vector3(scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat()),
                            new Vector3(scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat()),
                            new Vector3(scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat()));
                        builder.setOrientationMatrix(orientation);
                        scanner.nextLine();
                        break;
                    }
                    case "m":
                    {
                        // Use less aggressive trim() to behave consistently on file paths with Unicode characters regardless of locale.
                        String original = scanner.nextLine().trim();
                        builder.setGeometryFileName(makePortableFilePath(original));
                            // ^ allow portability from Windows to Mac/Linux and vice-versa
                        break;
                    }
                    case "M":
                    {
                        // Use less aggressive trim() to behave consistently on file paths with Unicode characters regardless of locale.
                        builder.setRelativeMasksPathName(makePortableFilePath(scanner.nextLine().trim()));
                        // ^ allow portability from Windows to Mac/Linux and vice-versa
                        break;
                    }
                    case "I":
                    {
                        // Use less aggressive trim() to behave consistently on file paths with Unicode characters regardless of locale.
                        builder.setRelativeFullResImagePathName(makePortableFilePath(scanner.nextLine().trim()));
                        // ^ allow portability from Windows to Mac/Linux and vice-versa
                        break;
                    }
                    case "i":
                    {
                        // Use less aggressive trim() to behave consistently on file paths with Unicode characters regardless of locale.
                        String filePath = makePortableFilePath(scanner.nextLine().trim());
                        File absoluteFile = new File(filePath);

                        if (absoluteFile.exists())
                        {
                            // Intentionally use absolute path since preview images are probably stored in cache
                            // rather than being contained within this project.
                            builder.setPreviewImageDirectory(absoluteFile);
                        }
                        else // Fallback for older projects that store relative paths
                        {
                            builder.setRelativePreviewImagePathName(filePath);
                        }

                        // ^ allow portability from Windows to Mac/Linux and vice-versa
                        break;
                    }
                    case "t":
                    {
                        // Use less aggressive trim() to behave consistently on file paths with Unicode characters regardless of locale.
                        builder.setRelativeSupportingFilesPathName(makePortableFilePath(scanner.nextLine().trim()));
                        // ^ allow portability from Windows to Mac/Linux and vice-versa
                        break;
                    }
                    case "p":
                    {
                        // Pose from quaternion
                        float x = scanner.nextFloat();
                        float y = scanner.nextFloat();
                        float z = scanner.nextFloat();
                        float i = scanner.nextFloat();
                        float j = scanner.nextFloat();
                        float k = scanner.nextFloat();
                        float qr = scanner.nextFloat();

                        unorderedCameraPoseList.add(Matrix4.fromQuaternion(i, j, k, qr)
                            .times(Matrix4.translate(-x, -y, -z)));

                        scanner.nextLine();
                        break;
                    }
                    case "P":
                    {
                        // Pose from matrix
                        Matrix4 newPose = Matrix4.fromRows(
                            new Vector4(scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat()),
                            new Vector4(scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat()),
                            new Vector4(scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat()),
                            new Vector4(scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat(), scanner.nextFloat()));

                       unorderedCameraPoseList.add(newPose);
                       break;
                    }
                    case "d": // Legacy format; generally used with synthetic data
                    case "D": // Legacy format from older IBRelight projects from PhotoScan / Metashape
                    {
                        // Skip cx / cy as they aren't used consistently
                        scanner.nextFloat();
                        scanner.nextFloat();

                        float aspect = scanner.nextFloat();
                        float focalLength = scanner.nextFloat();

                        // For Metashape projects read the sensor width; otherwise assume 32
                        float sensorWidth = "D".equals(id) ? scanner.nextFloat() : 32.0f;
                        float sensorHeight = sensorWidth / aspect;

                        builder.addCameraProjection(new SimpleProjection(
                            aspect, 2.0f * (float) StrictMath.atan2(sensorHeight, 2 * focalLength)));

                        // Skip any distortion parameters as they aren't used consistently
                        // and images are probably undistorted from PhotoScan/Metashape
                        scanner.nextLine();
                        break;
                    }
                    case "s":
                    {
                        float cx = scanner.nextFloat(); // relative to (0, 0)
                        float cy = scanner.nextFloat();

                        float aspect = scanner.nextFloat();
                        float focalLength = scanner.nextFloat();
                        float sensorWidth = scanner.nextFloat();
                        float sensorHeight = sensorWidth / aspect;
                        float k1 = scanner.nextFloat();
                        float k2 = scanner.nextFloat();
                        float k3 = scanner.nextFloat();
                        float k4 = scanner.nextFloat();
                        float p1 = scanner.nextFloat();
                        float p2 = scanner.nextFloat();
                        float b1 = scanner.nextFloat(); // fx - fy
                        float b2 = scanner.nextFloat(); // a.k.a. skew

                        Projection distortionProj = new DistortionProjection(
                            sensorWidth, sensorHeight,
                            focalLength + b1, focalLength,
                            cx, cy, k1, k2, k3, k4, p1, p2, b2
                        );

                        if (needsUndistort)
                        {
                            builder.addCameraProjection(distortionProj);
                        }
                        else
                        {
                            builder.addCameraProjection(new SimpleProjection(
                                distortionProj.getAspectRatio(), distortionProj.getVerticalFieldOfView()));
                        }

                        scanner.nextLine();
                        break;
                    }
                    case "e":
                    {
                        // Non-linear encoding
                        linearLuminanceList.add(scanner.nextDouble());
                        encodedLuminanceList.add((byte)scanner.nextShort());
                        scanner.nextLine();
                        break;
                    }
                    case "g":
                    {
                        // Gamma -- no longer used
//                        gamma = scanner.nextFloat();
                        scanner.nextLine();
                        break;
                    }
                    case "f":
                    {
                        // Skip "center/offset" parameters which are not consistent across all VSET files
                        // -- but make sure that they are parseable as a double as a safeguard for malformed files.
                        scanner.nextDouble();
                        scanner.nextDouble();

                        float aspect = scanner.nextFloat();
                        float fovy = (float)(scanner.nextFloat() * Math.PI / 180.0);

                        builder.addCameraProjection(new SimpleProjection(aspect, fovy));

                        scanner.nextLine();
                        break;
                    }
                    case "l":
                    {
                        float x = scanner.nextFloat();
                        float y = scanner.nextFloat();
                        float z = scanner.nextFloat();

                        float r = scanner.nextFloat();
                        float g = scanner.nextFloat();
                        float b = scanner.nextFloat();

                        builder.addLight(new Vector3(x, y, z), new Vector3(r, g, b));

                        // Skip the rest of the line
                        scanner.nextLine();
                        break;
                    }
                    case "v":
                    case "vd":
                    {
                        int poseId = scanner.nextInt();
                        int projectionId = scanner.nextInt();
                        int lightId = scanner.nextInt();

                        // Use less aggressive trim() to behave consistently on file paths with Unicode characters regardless of locale.
                        String imgFilename = makePortableFilePath(scanner.nextLine().trim());

                        if ("vd".equals(id))
                        {
                            // commit as disabled
                            builder.setCurrentCameraPose(unorderedCameraPoseList.get(poseId))
                                .setCurrentCameraProjectionIndex(projectionId)
                                .setCurrentLightIndex(lightId)
                                .commitCurrentViewAsDisabled(new File(imgFilename));
                            break;
                        }
                        builder.setCurrentCameraPose(unorderedCameraPoseList.get(poseId))
                            .setCurrentCameraProjectionIndex(projectionId)
                            .setCurrentLightIndex(lightId)
                            .commitCurrentView(new File(imgFilename));
                        break;
                    }
                    case "k":
                    {
                        int cameraId = scanner.nextInt();

                        // Use less aggressive trim() to behave consistently on file paths with Unicode characters regardless of locale.
                        String imgFilename = makePortableFilePath(scanner.nextLine().trim());
                        // ^ allow portability from Windows to Mac/Linux and vice-versa

                        builder.addMask(cameraId, imgFilename);
                        break;
                    }
                    case "z":
                        String name = scanner.next();
                        if (settings.exists(name))
                        {
                            Class<?> type = settings.getType(name);
                            if (type.isAssignableFrom(String.class))
                            {
                                // Use less aggressive trim() to behave consistently on strings with Unicode characters regardless of locale.
                                settings.set(name, scanner.nextLine().trim());
                            }
                            else if (type.isAssignableFrom(Boolean.class))
                            {
                                // boolean setting
                                // use nextLine rather than next so that in the case of a premature line break,
                                // it doesn't suppress the next line in the file.
                                String next = WHITESPACE.split(scanner.nextLine().strip())[0]; // Only take the first token on the line
                                settings.set(name, Boolean.parseBoolean(next.substring(0, Math.min(5, next.length())).trim()));
                            }
                            else if (Number.class.isAssignableFrom(type))
                            {
                                // Must be a number.
                                Number nextNumber = NumberHelper.tryNextNumber(scanner);
                                @SuppressWarnings("unchecked")
                                Number convertedValue = NumberHelper.convertNumber(nextNumber, (Class<? extends Number>) type);

                                if (convertedValue != null)
                                {
                                    settings.set(name, convertedValue);
                                    scanner.nextLine(); // Ignore rest of line
                                }
                                else if (nextNumber != null)
                                {
                                    LOG.warn("Could not parse setting \"{}={}\" as numeric type {}.", name, nextNumber, type);
                                    scanner.nextLine(); // Ignore rest of line
                                }
                                else
                                {
                                    LOG.warn("Could not parse setting \"{}={}\" as any numeric type.", name, scanner.nextLine());
                                }
                            }
                            else if (type.isEnum())
                            {
                                // use nextLine rather than next so that in the case of a premature line break,
                                // it doesn't suppress the next line in the file.
                                String next = WHITESPACE.split(scanner.nextLine().strip())[0]; // Only take the first token on the line
                                try
                                {
                                    @SuppressWarnings({"unchecked", "rawtypes"})
                                    Enum<?> value = NumberHelper.parseEnum(next, (Class<? extends Enum>) type);
                                    settings.set(name, value);
                                }
                                catch (IllegalArgumentException e)
                                {
                                    LOG.warn("Could not parse setting \"{}={}\" as enum type {}.", name, next, type, e);
                                }
                            }
                            else
                            {
                                LOG.warn("Setting type for \"{}\" not supported in view set files: {}", name, type);
                            }
                        }
                        else
                        {
                            LOG.warn("Setting does not exist: {}", name);
                            scanner.nextLine();
                        }
                        break;
                    case "zr":
                        // resource file
                        // Use less aggressive trim() to behave consistently on file paths with Unicode characters regardless of locale.
                        resourceMap.put(scanner.next(), new File(makePortableFilePath(scanner.nextLine().trim())));
                        break;
                    default:
                        // Skip unrecognized line
                        scanner.nextLine();
                }
            }
        }

        builder.applySettings(settings);
        builder.addResourceFiles(resourceMap);

        // Tonemapping
        double[] linearLuminanceValues = new double[linearLuminanceList.size()];
        Arrays.setAll(linearLuminanceValues, linearLuminanceList::get);

        byte[] encodedLuminanceValues = new byte[encodedLuminanceList.size()];
        for (int i = 0; i < encodedLuminanceValues.length; i++)
        {
            encodedLuminanceValues[i] = encodedLuminanceList.get(i);
        }

        builder.setTonemapping(linearLuminanceValues, encodedLuminanceValues);
        return builder;
    }

    private static @NotNull String makePortableFilePath(@NotNull String original)
    {
        return original
            .replace('/', File.separatorChar).replace('\\', File.separatorChar);
    }

    /**
     * Loads a view set from an input file.
     * By default, the view set's root directory as well as the supporting files directory will be set to the specified root.
     * The supporting files directory may be overridden by a directory specified in the file.
     * @param stream
     * @param root
     * @return The view set
     * @throws Exception If errors occur while reading the file.
     */
    private @NotNull ViewSetBuilder readFromStream(@NotNull InputStream stream, File root)
    {
        // Use root directory as supporting files directory
        ViewSetDirectories directories = new ViewSetDirectories();
        directories.setProjectRoot(root);
        directories.setSupportingFilesDirectory(root);
        directories.setFullResImagesNeedUndistort(true);
        return readFromStream(stream, directories);
    }

    /**
     * Loads a view set from an input file.
     * By default, the view set's root directory will be set to the parent directory of the specified file.
     * The supporting files directory will be set as specified by default but may be overridden by a directory specified in the file.
     * @param file The file to load
     * @param supportingFilesDirectory
     * @return The view set
     * @throws Exception If errors occur while reading the file.
     */
    public @NotNull ViewSetBuilder readFromFile(@NotNull File file, File supportingFilesDirectory) throws IOException
    {
        try (InputStream stream = new FileInputStream(file))
        {
            ViewSetDirectories directories = new ViewSetDirectories();
            directories.setProjectRoot(file.getParentFile());
            directories.setSupportingFilesDirectory(supportingFilesDirectory);
            directories.setFullResImagesNeedUndistort(true);
            return readFromStream(stream, directories);
        }
    }

    /**
     * Loads a view set from an input file.
     * By default, the view set's root directory and supporting files directory will be set to the parent directory of the specified file.
     * The supporting files directory may be specified by a directory specified in the file, otherwise it will be left null.
     * @param file The file to load
     * @return A builder for the view set that can be created by calling the builder's finish() method
     * after any additional options are specified.
     * @throws IOException If I/O errors occur while reading the file.
     */
    public @NotNull ViewSetBuilder readFromFile(@NotNull File file) throws IOException
    {
        try (InputStream stream = new FileInputStream(file))
        {
            return readFromStream(stream, file.getParentFile());
        }
    }
}
