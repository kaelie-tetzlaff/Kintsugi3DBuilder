/*
 * Copyright (c) 2019 - 2026 Seth Berrier, Kaelie Tetzlaff, Jacob Buelow, Luke Denney, Ian Anderson, Zoe Cuthrell, Blane Suess, Isaac Tesch,
 *                           Nathaniel Willius, Atlas Collins, Simon Cao, Joe Luther, Jakob Schmucki, Nathan Sunday, Joseph O'Connor
 * Copyright (c) 2019 The Regents of the University of Minnesota
 *
 * Licensed under GPLv3 (http://www.gnu.org/licenses/gpl-3.0.html).
 */

package kintsugi3d.builder.io;

import kintsugi3d.builder.core.viewset.DistortionProjection;
import kintsugi3d.builder.core.viewset.SimpleProjection;
import kintsugi3d.builder.core.viewset.ViewSet;
import kintsugi3d.builder.core.viewset.ViewSetBuilder;
import kintsugi3d.gl.vecmath.Matrix4;
import kintsugi3d.gl.vecmath.Vector3;
import kintsugi3d.gl.vecmath.Vector4;
import org.jetbrains.annotations.NotNull;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads a COLMAP sparse model from images.txt or images.bin and the matching
 * cameras.txt or cameras.bin in the same directory. The image directory must
 * be supplied separately in {@link ViewSetDirectories}. SIMPLE_PINHOLE,
 * PINHOLE, SIMPLE_RADIAL, RADIAL, and OPENCV cameras are supported; other
 * models must first be undistorted/exported as a supported pinhole model.
 * As with the other readers, disabling undistortion uses a centered simple
 * projection, so the input images must already be undistorted.
 *
 * @see <a href="https://colmap.github.io/format.html">COLMAP output format</a>
 */
public final class ViewSetReaderFromCOLMAP implements ViewSetReader
{
    private static final ViewSetReaderFromCOLMAP INSTANCE = new ViewSetReaderFromCOLMAP();

    public static ViewSetReaderFromCOLMAP getInstance()
    {
        return INSTANCE;
    }

    private ViewSetReaderFromCOLMAP()
    {
    }

    @Override
    public @NotNull ViewSetBuilder readFromFile(@NotNull File cameraFile, @NotNull ViewSetDirectories directories) throws IOException
    {
        boolean binary;
        if (cameraFile.getName().equals("images.bin"))
        {
            binary = true;
        }
        else if (cameraFile.getName().equals("images.txt"))
        {
            binary = false;
        }
        else
        {
            throw new IOException("Select COLMAP images.txt or images.bin: " + cameraFile);
        }
        File parent = cameraFile.getAbsoluteFile().getParentFile();
        directories.setProjectRoot(parent);
        try (InputStream stream = new FileInputStream(cameraFile))
        {
            return read(stream, directories, binary);
        }
    }

    /**
     * Reads text-formatted images from the stream and cameras.txt from the project root.
     * The caller owns the stream.
     */
    @Override
    public @NotNull ViewSetBuilder readFromStream(@NotNull InputStream stream, @NotNull ViewSetDirectories directories) throws IOException
    {
        return read(stream, directories, false);
    }

    private ViewSetBuilder read(InputStream stream, ViewSetDirectories directories, boolean binary) throws IOException
    {
        if (directories.getProjectRoot() == null)
        {
            throw new IOException("COLMAP project root must contain the matching cameras file");
        }
        Map<Integer, DistortionProjection> cameras;
        File camerasFile = new File(directories.getProjectRoot(), binary ? "cameras.bin" : "cameras.txt");
        try (InputStream cameraStream = new FileInputStream(camerasFile))
        {
            cameras = binary ? readBinaryCameras(cameraStream) : readTextCameras(cameraStream);
        }

        ViewSetBuilder builder = ViewSet.getBuilder(directories.getProjectRoot(), directories.getSupportingFilesDirectory(), 0);
        Map<Integer, Integer> projectionIndices = new HashMap<>();
        for (var entry : cameras.entrySet())
        {
            DistortionProjection projection = entry.getValue();
            projectionIndices.put(entry.getKey(), builder.getNextCameraProjectionIndex());
            builder.addCameraProjection(directories.isFullResImagesNeedUndistort() ? projection
                : new SimpleProjection(projection.getAspectRatio(), projection.getVerticalFieldOfView()));
        }
        Set<Integer> imageIds = new HashSet<>();
        Set<String> imageNames = new HashSet<>();
        if (binary)
        {
            readBinaryImages(stream, builder, projectionIndices, imageIds, imageNames);
        }
        else
        {
            readTextImages(stream, builder, projectionIndices, imageIds, imageNames);
        }
        if (imageIds.isEmpty())
        {
            throw new IOException("COLMAP model contains no registered images");
        }
        builder.addLight(Vector3.ZERO, Vector3.ZERO);
        builder.setFullResImageDirectory(directories.getFullResImageDirectory());
        return builder;
    }

    private static Map<Integer, DistortionProjection> readTextCameras(InputStream stream) throws IOException
    {
        Map<Integer, DistortionProjection> result = new LinkedHashMap<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        String line;
        int lineNumber = 0;
        while ((line = reader.readLine()) != null)
        {
            lineNumber++;
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#"))
            {
                continue;
            }
            String[] fields = line.split("\\s+");
            try
            {
                if (fields.length < 4)
                {
                    throw new IllegalArgumentException("missing camera fields");
                }
                int id = parseId(fields[0]);
                int count = parameterCount(fields[1]);
                if (fields.length != 4 + count)
                {
                    throw new IllegalArgumentException("incorrect parameter count for " + fields[1]);
                }
                double[] params = new double[count];
                for (int i = 0; i < count; i++)
                {
                    params[i] = finite(fields[i + 4]);
                }
                putCamera(result, id, fields[1], finite(fields[2]), finite(fields[3]), params);
            }
            catch (IllegalArgumentException ex)
            {
                throw new IOException("Invalid COLMAP cameras.txt line " + lineNumber + ": " + ex.getMessage(), ex);
            }
        }
        return result;
    }

    private static Map<Integer, DistortionProjection> readBinaryCameras(InputStream stream) throws IOException
    {
        DataInputStream input = new DataInputStream(new BufferedInputStream(stream));
        Map<Integer, DistortionProjection> result = new LinkedHashMap<>();
        long count = readCount(input, "cameras");
        for (long i = 0; i < count; i++)
        {
            try
            {
                int id = validId(readInt(input));
                String model = modelName(readInt(input));
                double width = readLong(input);
                double height = readLong(input);
                double[] params = new double[parameterCount(model)];
                for (int j = 0; j < params.length; j++)
                {
                    params[j] = finite(readDouble(input));
                }
                putCamera(result, id, model, width, height, params);
            }
            catch (IllegalArgumentException ex)
            {
                throw new IOException("Invalid COLMAP binary camera: " + ex.getMessage(), ex);
            }
        }
        return result;
    }

    private static void putCamera(Map<Integer, DistortionProjection> cameras, int id, String model,
        double width, double height, double[] p)
    {
        if (width <= 0 || height <= 0 || width > Float.MAX_VALUE || height > Float.MAX_VALUE)
        {
            throw new IllegalArgumentException("invalid image dimensions");
        }
        boolean sharedFocal = model.equals("SIMPLE_PINHOLE") || model.equals("SIMPLE_RADIAL") || model.equals("RADIAL");
        double fx = p[0], fy = sharedFocal ? p[0] : p[1];
        if (fx <= 0 || fy <= 0)
        {
            throw new IllegalArgumentException("invalid focal length");
        }
        double cx = p[sharedFocal ? 1 : 2], cy = p[sharedFocal ? 2 : 3];
        double k1 = 0, k2 = 0, p1 = 0, p2 = 0;
        if (model.equals("SIMPLE_RADIAL") || model.equals("RADIAL"))
        {
            k1 = p[3];
            if (model.equals("RADIAL"))
            {
                k2 = p[4];
            }
        }
        else if (model.equals("OPENCV"))
        {
            k1 = p[4];
            k2 = p[5];
            // The undistortion shader uses Metashape's tangential coefficient order.
            p1 = p[7];
            p2 = p[6];
        }
        DistortionProjection projection = new DistortionProjection((float) width, (float) height,
            (float) fx, (float) fy, (float) cx, (float) cy, (float) k1, (float) k2, 0, 0, (float) p1, (float) p2, 0);
        if (cameras.putIfAbsent(id, projection) != null)
        {
            throw new IllegalArgumentException("duplicate camera ID " + id);
        }
    }

    private static int parameterCount(String model)
    {
        switch (model)
        {
            case "SIMPLE_PINHOLE": return 3;
            case "PINHOLE": return 4;
            case "SIMPLE_RADIAL": return 4;
            case "RADIAL": return 5;
            case "OPENCV": return 8;
            default: throw new IllegalArgumentException("unsupported COLMAP camera model " + model);
        }
    }

    private static String modelName(int id)
    {
        switch (id)
        {
            case 0: return "SIMPLE_PINHOLE";
            case 1: return "PINHOLE";
            case 2: return "SIMPLE_RADIAL";
            case 3: return "RADIAL";
            case 4: return "OPENCV";
            default: throw new IllegalArgumentException("unsupported COLMAP camera model ID " + id);
        }
    }

    private static void readTextImages(InputStream stream, ViewSetBuilder builder, Map<Integer, Integer> projections,
        Set<Integer> ids, Set<String> names) throws IOException
    {
        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        String line;
        int lineNumber = 0;
        while ((line = reader.readLine()) != null)
        {
            lineNumber++;
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#"))
            {
                continue;
            }
            String[] fields = line.split("\\s+", 10);
            try
            {
                if (fields.length != 10)
                {
                    throw new IllegalArgumentException("missing image fields");
                }
                double[] pose = new double[7];
                for (int i = 0; i < pose.length; i++)
                {
                    pose[i] = finite(fields[i + 1]);
                }
                addImage(builder, projections, ids, names, parseId(fields[0]), pose, parseId(fields[8]), fields[9]);
            }
            catch (IllegalArgumentException ex)
            {
                throw new IOException("Invalid COLMAP images.txt line " + lineNumber + ": " + ex.getMessage(), ex);
            }
            // The observations line is mandatory but can be empty.
            String observations;
            do
            {
                observations = reader.readLine();
                lineNumber++;
            }
            while (observations != null && observations.trim().startsWith("#"));
            if (observations == null)
            {
                throw new IOException("Missing observations line in COLMAP images.txt");
            }
        }
    }

    private static void readBinaryImages(InputStream stream, ViewSetBuilder builder, Map<Integer, Integer> projections,
        Set<Integer> ids, Set<String> names) throws IOException
    {
        DataInputStream input = new DataInputStream(new BufferedInputStream(stream));
        long count = readCount(input, "images");
        for (long i = 0; i < count; i++)
        {
            try
            {
                int id = validId(readInt(input));
                double[] pose = new double[7];
                for (int j = 0; j < pose.length; j++)
                {
                    pose[j] = finite(readDouble(input));
                }
                int cameraId = validId(readInt(input));
                ByteArrayOutputStream name = new ByteArrayOutputStream();
                int b;
                while ((b = input.readUnsignedByte()) != 0)
                {
                    name.write(b);
                }
                addImage(builder, projections, ids, names, id, pose, cameraId, name.toString(StandardCharsets.UTF_8.name()));
                long points = readCount(input, "image observations");
                for (long j = 0; j < points; j++)
                {
                    readLong(input);
                    readLong(input);
                    readLong(input);
                }
            }
            catch (IllegalArgumentException ex)
            {
                throw new IOException("Invalid COLMAP binary image: " + ex.getMessage(), ex);
            }
        }
    }

    private static void addImage(ViewSetBuilder builder, Map<Integer, Integer> projections, Set<Integer> ids,
        Set<String> names, int id, double[] q, int cameraId, String name)
    {
        Integer projection = projections.get(cameraId);
        if (projection == null)
        {
            throw new IllegalArgumentException("image references unknown camera ID " + cameraId);
        }
        if (name.isEmpty() || !ids.add(id) || !names.add(name))
        {
            throw new IllegalArgumentException("empty or duplicate image ID/name: " + id + " " + name);
        }
        double norm = Math.sqrt(q[0]*q[0] + q[1]*q[1] + q[2]*q[2] + q[3]*q[3]);
        if (!Double.isFinite(norm) || norm < 1e-12)
        {
            throw new IllegalArgumentException("invalid quaternion for image " + id);
        }
        double w = q[0]/norm, x = q[1]/norm, y = q[2]/norm, z = q[3]/norm;
        // COLMAP world-to-camera coordinates are right/down/forward; rendering uses right/up/back.
        Matrix4 pose = Matrix4.fromRows(
            new Vector4((float)(1 - 2*(y*y + z*z)), (float)(2*(x*y - z*w)), (float)(2*(x*z + y*w)), (float)q[4]),
            new Vector4((float)(-2*(x*y + z*w)), (float)(-1 + 2*(x*x + z*z)), (float)(-2*(y*z - x*w)), (float)-q[5]),
            new Vector4((float)(-2*(x*z - y*w)), (float)(-2*(y*z + x*w)), (float)(-1 + 2*(x*x + y*y)), (float)-q[6]),
            new Vector4(0, 0, 0, 1));
        builder.setCurrentCameraPose(pose).setCurrentCameraProjectionIndex(projection).setCurrentLightIndex(0)
            .commitCurrentView(new File(name));
    }

    private static int parseId(String text)
    {
        return validId(Integer.parseUnsignedInt(text));
    }

    private static int validId(int id)
    {
        if (id == -1)
        {
            throw new IllegalArgumentException("invalid COLMAP ID");
        }
        return id;
    }

    private static double finite(String text)
    {
        return finite(Double.parseDouble(text));
    }

    private static double finite(double value)
    {
        if (!Double.isFinite(value) || Math.abs(value) > Float.MAX_VALUE)
        {
            throw new IllegalArgumentException("non-finite or out-of-range value");
        }
        return value;
    }

    private static int readInt(DataInputStream input) throws IOException
    {
        return Integer.reverseBytes(input.readInt());
    }

    private static long readLong(DataInputStream input) throws IOException
    {
        return Long.reverseBytes(input.readLong());
    }

    private static double readDouble(DataInputStream input) throws IOException
    {
        return Double.longBitsToDouble(readLong(input));
    }

    private static long readCount(DataInputStream input, String description) throws IOException
    {
        long count = readLong(input);
        if (count < 0 || count > Integer.MAX_VALUE)
        {
            throw new IOException("Invalid COLMAP " + description + " count: " + Long.toUnsignedString(count));
        }
        return count;
    }
}
