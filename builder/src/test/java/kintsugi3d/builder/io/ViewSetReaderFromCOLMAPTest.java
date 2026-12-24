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
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.core.viewset.ViewSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ViewSetReaderFromCOLMAPTest
{
    @TempDir Path root;

    private ViewSetDirectories directories(boolean undistort)
    {
        ViewSetDirectories result = new ViewSetDirectories();
        result.setProjectRoot(root.toFile());
        result.setFullResImageDirectory(root.resolve("photos").toFile());
        result.setFullResImagesNeedUndistort(undistort);
        return result;
    }

    private ViewSet readText(String cameras, String images, boolean undistort) throws Exception
    {
        Files.writeString(root.resolve("cameras.txt"), cameras);
        return ViewSetReaderFromCOLMAP.getInstance().readFromStream(
            new ByteArrayInputStream(images.getBytes(StandardCharsets.UTF_8)), directories(undistort)).finish();
    }

    @Test
    void importsTextPosesAndSharedCameras() throws Exception
    {
        ViewSet views = readText("# cameras\n42 OPENCV 1000 800 700 710 480 390 .1 .2 .03 .04\n"
                + "0 SIMPLE_RADIAL 600 400 500 300 200 .05\n",
            "# images\n7 1 0 0 0 1 2 3 42 folder/first image.jpg\n\n"
                + "8 0.7071067811865476 0 0 0.7071067811865476 4 5 6 42 second.jpg\n"
                + "1 2 -1\n9 1 0 0 0 0 0 0 0 third.jpg\n\n", true);
        assertEquals(3, views.getViewsSorted().size());
        View first = views.getViewsSorted().get(0);
        View second = views.getViewsSorted().get(1);
        assertEquals(new File("folder/first image.jpg"), first.getImageFile());
        assertEquals(first.getCameraProjectionIndex(), second.getCameraProjectionIndex());
        assertNotEquals(first.getCameraProjectionIndex(), views.getViewsSorted().get(2).getCameraProjectionIndex());
        assertEquals(root.resolve("photos").toFile(), views.getFullResImageDirectory());
        assertEquals(1, views.getLightCount());
        assertEquals(1, first.getCameraPose().get(0, 0), 1e-6);
        assertEquals(-1, first.getCameraPose().get(1, 1), 1e-6);
        assertEquals(-1, first.getCameraPose().get(2, 2), 1e-6);
        assertEquals(1, first.getCameraPose().get(0, 3), 1e-6);
        assertEquals(-2, first.getCameraPose().get(1, 3), 1e-6);
        assertEquals(-3, first.getCameraPose().get(2, 3), 1e-6);
        assertEquals(-1, second.getCameraPose().get(0, 1), 1e-6);
        assertEquals(-1, second.getCameraPose().get(1, 0), 1e-6);
        DistortionProjection projection = (DistortionProjection) first.getCameraProjection();
        assertEquals(700, projection.fx, 1e-6);
        assertEquals(710, projection.fy, 1e-6);
        assertEquals(480, projection.cx, 1e-6);
        assertEquals(.1, projection.k1, 1e-6);
        assertEquals(.2, projection.k2, 1e-6);
        assertEquals(.04, projection.p1, 1e-6);
        assertEquals(.03, projection.p2, 1e-6);
    }

    @Test
    void importsBinaryAndUndistortedProjection() throws Exception
    {
        ByteArrayOutputStream cameras = new ByteArrayOutputStream();
        DataOutputStream c = new DataOutputStream(cameras);
        leLong(c, 1); leInt(c, 17); leInt(c, 1); leLong(c, 640); leLong(c, 480);
        for (double value : new double[] {500, 510, 320, 240}) leDouble(c, value);
        Files.write(root.resolve("cameras.bin"), cameras.toByteArray());

        ByteArrayOutputStream images = new ByteArrayOutputStream();
        DataOutputStream i = new DataOutputStream(images);
        leLong(i, 1); leInt(i, 10);
        for (double value : new double[] {1, 0, 0, 0, 1, 2, 3}) leDouble(i, value);
        leInt(i, 17);
        i.write("sub/image.jpg".getBytes(StandardCharsets.UTF_8)); i.writeByte(0);
        leLong(i, 1); leDouble(i, 5); leDouble(i, 6); leLong(i, -1);
        Path imageFile = root.resolve("images.bin");
        Files.write(imageFile, images.toByteArray());
        ViewSet views = ViewSetReaderFromCOLMAP.getInstance().readFromFile(imageFile.toFile(), directories(false)).finish();
        View view = views.getViewsSorted().get(0);
        assertEquals(new File("sub/image.jpg"), view.getImageFile());
        assertInstanceOf(SimpleProjection.class, view.getCameraProjection());
        assertEquals(640.0 / 480.0, view.getCameraProjection().getAspectRatio(), 1e-6);
        assertEquals(-3, view.getCameraPose().get(2, 3), 1e-6);
    }

    @Test
    void rejectsUnsupportedOrMalformedModels() throws Exception
    {
        assertThrows(IOException.class, () -> readText("1 OPENCV_FISHEYE 10 10 1 1 5 5 0 0 0 0\n", "", true));
        assertThrows(IOException.class, () -> readText("1 PINHOLE 10 10 1 1 5\n", "", true));
        assertThrows(IOException.class, () -> readText("1 PINHOLE 10 10 1 1 5 5\n", "1 1 0 0 0 0 0 0 2 a.jpg\n\n", true));
        assertThrows(IOException.class, () -> readText("1 PINHOLE 10 10 1 1 5 5\n", "1 0 0 0 0 0 0 0 1 a.jpg\n\n", true));
        assertThrows(IOException.class, () -> readText("1 PINHOLE 10 10 1 1 5 5\n", "1 1 0 0 0 0 0 0 1 a.jpg\n", true));
    }

    @Test
    void rejectsTruncatedBinary() throws Exception
    {
        Files.write(root.resolve("cameras.bin"), new byte[] {1, 0});
        Path imageFile = root.resolve("images.bin");
        Files.write(imageFile, new byte[8]);
        assertThrows(IOException.class, () -> ViewSetReaderFromCOLMAP.getInstance().readFromFile(imageFile.toFile(), directories(true)));
    }

    private static void leInt(DataOutputStream output, int value) throws IOException
    {
        output.writeInt(Integer.reverseBytes(value));
    }

    private static void leLong(DataOutputStream output, long value) throws IOException
    {
        output.writeLong(Long.reverseBytes(value));
    }

    private static void leDouble(DataOutputStream output, double value) throws IOException
    {
        leLong(output, Double.doubleToRawLongBits(value));
    }
}
