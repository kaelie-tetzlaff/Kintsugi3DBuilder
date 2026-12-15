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
import kintsugi3d.gl.vecmath.Matrix3;
import kintsugi3d.gl.vecmath.Matrix4;
import kintsugi3d.gl.vecmath.Vector3;
import kintsugi3d.gl.vecmath.Vector4;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Handles loading view sets from the VSET text file format
 */
public final class ViewSetReaderFromVSET implements ViewSetReader
{
    private static final Logger LOG = LoggerFactory.getLogger(ViewSetReaderFromVSET.class);

    private static final ViewSetReaderFromVSET INSTANCE = new ViewSetReaderFromVSET();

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
        boolean needsUndistort = directories.isFullResImagesNeedUndistort();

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
                        scanner.next();
                        scanner.next();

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
                                settings.set(name, Boolean.parseBoolean(scanner.next()));
                                scanner.nextLine(); // Ignore rest of line
                            }
                            else if (Number.class.isAssignableFrom(type))
                            {
                                // Must be a number.
                                Number nextNumber = tryNextNumber(scanner);
                                @SuppressWarnings("unchecked")
                                Number convertedValue = convertNumber(nextNumber, (Class<? extends Number>) type);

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
                                    LOG.warn("Could not parse setting \"{}\" as any numeric type: {}", name, scanner.nextLine());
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

    private static @Nullable Number tryNextNumber(@NotNull Scanner scanner)
    {
        if (scanner.hasNextInt())
        {
            return scanner.nextInt();
        }
        else if (scanner.hasNextLong())
        {
            return scanner.nextLong();
        }
        else if (scanner.hasNextDouble())
        {
            return scanner.nextDouble();
        }
        else if (scanner.hasNextFloat())
        {
            // Only necessary for formatting like "0.5f"
            return scanner.nextFloat();
        }
        else
        {
            return null;
        }
    }

    private static @Nullable Number convertNumber(@Nullable Number number, @NotNull Class<? extends Number> type)
    {
        if (number == null || type.isAssignableFrom(number.getClass()))
        {
            // Avoid changes if not necessary (if the types already match, or type is generic enough it doesn't matter).
            return number;
        }
        else
        {
            // If we didn't fall into the first case, then type is not assignable from number (whose type is a concrete subclass of Number).
            // Therefore, the only other possibility that can possibly be satisfied is that it is a specific subclass that we can convert to.
            // Order should not matter for these cases since only one of these type conditions can be satisfied at a time.
            if (type == Double.class)
            {
                return number.doubleValue();
            }
            else if (type == Float.class)
            {
                return number.floatValue();
            }
            else
            {
                long longValue = number.longValue();
                double doubleValue = number.doubleValue();

                // Make sure that if the number is floating-point, it can be converted to an integral value exactly.
                //noinspection FloatingPointEquality
                if ((!(number instanceof Double) && !(number instanceof Float)) ||
                    // Long.MAX_VALUE is a special edge case that is not representable as a double
                    // but passes the equality test due to how Long.MAX_VALUE is rounded up to a double.
                    // Long.MIN_VALUE is ambiguous between truly equalling -2^63,
                    // or a lower number like -2^63 - 1 which is forced to a double but rounds to -2^63.
                    // The asymmetry of checking longs at the lower bound and doubles at the upper bound
                    // is necessary due to the fact that -2^63 is exactly representable as a double, while 2^63 - 1 is not.
                    // This does mean that Long.MIN_VALUE represented as a double cannot go through this conversion,
                    // despite being technically numerically equal.
                    // Hence the range that can be converted from double to long is the symmetric bounds [-2^63+1024, 2^63-1024]
                    // (excluding numbers unrepresentable as a double due to rounding).
                    ((double)longValue == doubleValue && longValue != Long.MIN_VALUE && doubleValue != (double)Long.MAX_VALUE))
                {
                    if (type == Long.class)
                    {
                        return longValue;
                    }
                    else if (type == Integer.class)
                    {
                        return longValue >= Integer.MIN_VALUE && longValue <= Integer.MAX_VALUE ? number.intValue() : null;
                    }
                    else if (type == Short.class)
                    {
                        return longValue >= Short.MIN_VALUE && longValue <= Short.MAX_VALUE ? number.shortValue() : null;
                    }
                    else if (type == Byte.class)
                    {
                        return longValue >= Byte.MIN_VALUE && longValue <= Byte.MAX_VALUE ? number.byteValue() : null;
                    }
                }

                // Failure case
                return null;
            }
        }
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
