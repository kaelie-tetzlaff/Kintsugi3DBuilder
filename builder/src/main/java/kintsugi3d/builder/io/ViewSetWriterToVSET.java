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

import kintsugi3d.builder.core.viewset.ReadonlyViewSet;
import kintsugi3d.builder.core.viewset.View;
import kintsugi3d.builder.state.settings.Setting;
import kintsugi3d.gl.vecmath.Matrix3;
import kintsugi3d.gl.vecmath.Matrix4;
import kintsugi3d.gl.vecmath.Vector3;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.List;

public final class ViewSetWriterToVSET implements ViewSetWriter
{
    private static final ViewSetWriter INSTANCE = new ViewSetWriterToVSET();

    public static ViewSetWriter getInstance()
    {
        return INSTANCE;
    }

    private ViewSetWriterToVSET()
    {
    }

    private static void writePoseMatrix(@NotNull View view, @NotNull PrintStream out)
    {
        Matrix4 pose = view.getCameraPose();

        // TODO validate quaternion computation
//            Matrix3 rot = new Matrix3(pose);
//            if (rot.determinant() == 1.0f)
//            {
//                // No scale - use quaternion
//                Vector4 quat = rot.toQuaternion();
//                Vector4 loc = pose.getColumn(3);
//                out.printf("p\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\n",
//                            loc.x, loc.y, loc.z, quat.x, quat.y, quat.z, quat.w);
//            }
//            else
        //{
        // Write a general 4x4 matrix
        out.printf("P\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\n",
            pose.get(0, 0), pose.get(0, 1), pose.get(0, 2), pose.get(0, 3),
            pose.get(1, 0), pose.get(1, 1), pose.get(1, 2), pose.get(1, 3),
            pose.get(2, 0), pose.get(2, 1), pose.get(2, 2), pose.get(2, 3),
            pose.get(3, 0), pose.get(3, 1), pose.get(3, 2), pose.get(3, 3));
        //}
    }

    private static void writeView(@NotNull View view, int viewIndex, @NotNull PrintStream out)
    {
        String identifier = view.isEnabled() ? "v" : "vd";
        out.printf("%s\t%d\t%d\t%d\t%s\n", identifier, viewIndex,
            view.getCameraProjectionIndex(), view.getLightIndex(), view.getImageFile());
    }

    @Override
    public void writeToStream(@NotNull ReadonlyViewSet viewSet, OutputStream outputStream)
    {
        PrintStream out = new PrintStream(outputStream, false, StandardCharsets.UTF_8);
        out.print("# Created by Kintsugi 3D Builder\n");

        out.print("\n# ViewSet UUID\n");
        out.printf("U %s\n", viewSet.getUUID());

        if (viewSet.getGeometryFileName() != null)
        {
            out.print("\n# Geometry file name (mesh)\n");
            out.printf("m %s\n", viewSet.getGeometryFileName());
        }

        out.print("\n# Full resolution image file path\n");
        out.printf("I %s\n", viewSet.getRelativeFullResImagePathName());

        out.print("\n# Preview resolution image file path\n");
        out.printf("i %s\n", viewSet.getPreviewImageDirectory().getAbsolutePath());

        out.print("\n# Supporting files (texture fit results) file path\n");
        out.printf("t %s\n", viewSet.getRelativeSupportingFilesPathName());

        out.print("\n# Estimated near and far planes\n");
        out.printf("c\t%.8f\t%.8f\n", viewSet.getRecommendedNearPlane(), viewSet.getRecommendedFarPlane());

        View primaryView = viewSet.getPrimaryView();
        View orientationView = viewSet.getOrientationView();

        // getViewsSorted returns a copy.
        // Want views sorted by original GPU index to preserve the original order when the view set was loaded.
        List<View> viewsCopy = viewSet.getViewsSorted();

        int primaryViewIndex;
        int orientationViewIndex;

        if (primaryView != null)
        {
            primaryViewIndex = viewsCopy.indexOf(primaryView);
        }
        else
        {
            primaryViewIndex = -1;
        }

        if (orientationView != null)
        {
            orientationViewIndex = viewsCopy.indexOf(orientationView);
        }
        else
        {
            orientationViewIndex = -1;
        }

        // Correct for the primary view selection index being moved to 0 when written to the vset file
        int correctedOrientationViewIndex = orientationViewIndex;
        if (orientationViewIndex >= 0)
        {
            if (primaryViewIndex == correctedOrientationViewIndex)
            {
                correctedOrientationViewIndex = 0;
            }
            else if (primaryViewIndex > correctedOrientationViewIndex)
            {
                correctedOrientationViewIndex += 1;
            }
        }

        out.print("\n# Reference orientation view index\n");
        out.printf("O %d\n\n", correctedOrientationViewIndex);

        out.print("# Reference View Pose Rotation (degrees)\n");
        out.printf("r %s\n\n", viewSet.getOrientationViewRotationDegrees());

        Matrix3 orientation = viewSet.getOrientationMatrix();
        if (orientation != null)
        {
            out.print("# Orientation matrix\n");
            out.printf("or\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\n",
                orientation.get(0, 0), orientation.get(0, 1), orientation.get(0, 2),
                orientation.get(1, 0), orientation.get(1, 1), orientation.get(1, 2),
                orientation.get(2, 0), orientation.get(2, 1), orientation.get(2, 2));
        }

        Vector3 objectTranslation = viewSet.getObjectTranslation();
        if (objectTranslation != null)
        {
            out.print("# Object translation\n");
            out.printf("ot\t%.8f\t%.8f\t%.8f\n", objectTranslation.x, objectTranslation.y, objectTranslation.z);
        }

        out.print("# Object scale\n");
        out.printf("os\t%.8f\n", viewSet.getObjectScale());

        boolean firstSetting = true;
        for (Setting setting : viewSet.getProjectSettings())
        {
            if (firstSetting) // print only for the first setting; do not print at all if no settings
            {
                out.print("\n# Additional settings\n");
                firstSetting = false;
            }

            out.print("z ");
            out.print(setting.getName());
            out.print(' ');

            Object value = setting.getValue();
            if (setting instanceof Enum<?> && value != null)
            {
                // Attempt to be more robust for round trip writing and reading in case an Enum overrides toString().
                out.printf("%s\n", ((Enum<?>) value).name());
            }
            else
            {
                out.printf("%s\n", value);
            }
            out.printf("%s\n", value);
        }

        if (!viewSet.getResourceMap().isEmpty())
        {
            out.print("\n# Resource files\n");

            for (var resource : viewSet.getResourceMap().entrySet())
            {
                out.print("zr ");
                out.print(resource.getKey());
                out.print(' ');
                out.printf("%s\n", resource.getValue());
            }
        }

        if (viewSet.hasMasks())
        {
            out.print("\n# Masks directory\n");
            out.printf("M %s\n", viewSet.getRelativeMaskPathName());

            out.printf("\n# %d masks\n", viewsCopy.stream().filter(view -> view.getMaskFile() != null).count());
            for (int i = 0; i < viewsCopy.size(); i++)
            {
                File maskFile = viewsCopy.get(i).getMaskFile();
                if (maskFile != null)
                {
                    out.printf("%s\n", MessageFormat.format("k\t{0}\t{1}", i, maskFile.getName()));
                }
            }
        }

        out.printf("\n# %d%s\n", viewSet.getCameraProjectionCount(), viewSet.getCameraProjectionCount() == 1 ? " Sensor" : " Sensors");
        for (int i = 0; i < viewSet.getCameraProjectionCount(); i++)
        {
            out.printf("%s\n", viewSet.getCameraProjection(i).toVSETString());
        }

        if (viewSet.hasCustomLuminanceEncoding())
        {
            double[] linearLuminanceValues = viewSet.getLinearLuminanceValues();
            byte[] encodedLuminanceValues = viewSet.getEncodedLuminanceValues();

            if (linearLuminanceValues != null && encodedLuminanceValues != null) // Double-check in case of race conditions
            {
                out.print("\n# Luminance encoding: Munsell 2/3.5/5.6.5/8/9.5\n");
                out.print("#\tCIE-Y/100\tEncoded\n");

                for (int i = 0; i < linearLuminanceValues.length && i < encodedLuminanceValues.length; i++)
                {
                    out.printf("e\t%.8f\t\t%3d\n", linearLuminanceValues[i], 0x00FF & encodedLuminanceValues[i]);
                }
            }
        }

        out.printf("\n# %d%s\n", viewsCopy.size(), viewsCopy.size() == 1 ? " Camera" : " Cameras");

        // Enabled photos
        for (View view : viewsCopy)
        {
            writePoseMatrix(view, out);
        }

        if (viewSet.getLightCount() > 0)
        {
            out.printf("\n# %d%s\n", viewSet.getLightCount(), viewSet.getLightCount() == 1 ? " Light" : " Lights");
            for (int id = 0; id < viewSet.getLightCount(); id++)
            {
                Vector3 pos = viewSet.getLightPosition(id);
                Vector3 intensity = viewSet.getLightIntensity(id);
                out.printf("l\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\t%.8f\n", pos.x, pos.y, pos.z, intensity.x, intensity.y, intensity.z);
            }
        }

        out.printf("\n# %d%s\n", viewsCopy.size(), viewsCopy.size() == 1 ? " View" : " Views");

        if (primaryViewIndex >= 0)
        {
            // Primary view first (so that next time the view set is loaded it will be index 0)
            writeView(primaryView, primaryViewIndex, out);
        }

        for (int i = 0; i < viewsCopy.size(); i++)
        {
            if (i != primaryViewIndex)
            {
                writeView(viewsCopy.get(i), i, out);
            }
        }

        out.close();
    }
}
