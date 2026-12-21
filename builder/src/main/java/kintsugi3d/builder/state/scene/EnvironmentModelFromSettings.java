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

package kintsugi3d.builder.state.scene;

import javafx.scene.paint.Color;
import kintsugi3d.builder.core.Global;
import kintsugi3d.builder.state.project.EnvironmentSettings;
import kintsugi3d.gl.vecmath.Matrix4;
import kintsugi3d.gl.vecmath.Vector3;
import kintsugi3d.util.EncodableColorImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileNotFoundException;

public abstract class EnvironmentModelFromSettings implements EnvironmentModel
{
    private static final Logger LOG = LoggerFactory.getLogger(EnvironmentModelFromSettings.class);

    private long lastEnvironmentMapTime;
    private long lastBackplateTime;

    private volatile boolean environmentMapLoaded = false;
    private volatile boolean backplateLoaded = false;

    protected abstract EnvironmentSettings getEnvironmentSettings();

    protected abstract void onEnvironmentMapImageLoaded(@Nullable EncodableColorImage environmentMapImage);

    @Override
    public final @NotNull Vector3 getEnvironmentColor()
    {
        if (isEnabled())
        {
            EnvironmentSettings selectedEnvironment = getEnvironmentSettings();
            if (selectedEnvironment.isEnvironmentColorEnabled() && (environmentMapLoaded || !selectedEnvironment.isEnvironmentImageEnabled()))
            {
                Color color = selectedEnvironment.getEnvironmentColor();
                return new Vector3((float) color.getRed(), (float) color.getGreen(), (float) color.getBlue())
                    .times((float) selectedEnvironment.getEnvironmentColorIntensity());
            }
            else if (selectedEnvironment.isEnvironmentImageEnabled() && environmentMapLoaded)
            {
                return new Vector3((float) selectedEnvironment.getEnvironmentColorIntensity());
            }
            else
            {
                return Vector3.ZERO;
            }
        }
        else
        {
            return Vector3.ZERO;
        }
    }

    @Override
    public final @NotNull Vector3 getBackgroundColor()
    {
        if (isEnabled())
        {
            EnvironmentSettings selectedEnvironment = getEnvironmentSettings();

            if (selectedEnvironment.isBackplateColorEnabled() && (backplateLoaded || !selectedEnvironment.isBackplateImageEnabled()))
            {
                Color color = selectedEnvironment.getBackplateColor();
                return new Vector3((float) color.getRed(), (float) color.getGreen(), (float) color.getBlue())
                    .times((float) selectedEnvironment.getBackgroundIntensity());
            }
            else if (selectedEnvironment.isBackplateImageEnabled() && backplateLoaded)
            {
                return new Vector3((float) selectedEnvironment.getBackgroundIntensity());
            }
            else if (selectedEnvironment.isEnvironmentColorEnabled() && (environmentMapLoaded || !selectedEnvironment.isEnvironmentImageEnabled()))
            {
                Color color = selectedEnvironment.getEnvironmentColor();
                return new Vector3((float) color.getRed(), (float) color.getGreen(), (float) color.getBlue())
                    .times((float)(selectedEnvironment.getBackgroundIntensity() * selectedEnvironment.getEnvironmentColorIntensity()));
            }
            else if (selectedEnvironment.isEnvironmentImageEnabled() && environmentMapLoaded)
            {
                return new Vector3((float)(selectedEnvironment.getBackgroundIntensity() * selectedEnvironment.getEnvironmentColorIntensity()));
            }
            else
            {
                return Vector3.ZERO;
            }
        }
        else
        {
            return Vector3.ZERO;
        }
    }

    public final void loadEnvironmentMap(@NotNull File newFile)
    {
        boolean wasEnvironmentMapLoaded = environmentMapLoaded;
        environmentMapLoaded = false;
        long lastModified = newFile.lastModified();

        new Thread(() ->
        {
            try
            {
                LOG.info("Loading environment map file {}", newFile.getName());
                EncodableColorImage environmentMapImage = Global.io().loadEnvironmentMap(newFile);
                onEnvironmentMapImageLoaded(environmentMapImage);
            }
            catch (FileNotFoundException e)
            {
                LOG.error("Failed to find environment map file '{}'", newFile.getName(), e);
                environmentMapLoaded = wasEnvironmentMapLoaded; // rollback state
                return;
            }
            catch (RuntimeException e)
            {
                LOG.error("Failed to load environment map file '{}'", newFile.getName(), e);
                environmentMapLoaded = wasEnvironmentMapLoaded; // rollback state
                return;
            }

            if (isEnabled())
            {
                getEnvironmentSettings().setEnvironmentLoaded(true);
            }

            environmentMapLoaded = true;
            lastEnvironmentMapTime = lastModified;

        }).start();
    }

    public final void loadBackplate(@NotNull File newFile)
    {
        boolean wasBackplateLoaded = backplateLoaded;

        backplateLoaded = false;
        lastBackplateTime = newFile.lastModified();
        backplateLoaded = true;

        new Thread(() ->
        {
            try
            {
                LOG.info("Loading backplate file {}", newFile.getName());
                Global.io().loadBackplate(newFile);
            }
            catch (FileNotFoundException e)
            {
                LOG.error("Failed to find backplate file '{}':", newFile.getName(), e);
                backplateLoaded = wasBackplateLoaded; // rollback state
                return;
            }
            catch (RuntimeException e)
            {
                LOG.error("Failed to load backplate file '{}'", newFile.getName(), e);
                backplateLoaded = wasBackplateLoaded; // rollback state
                return;
            }

            if (isEnabled())
            {
                getEnvironmentSettings().setBackplateLoaded(true);
            }
        })
        .start();
    }

    @Override
    public final @NotNull BackgroundMode getBackgroundMode()
    {
        EnvironmentSettings selectedEnvironment = getEnvironmentSettings();
        if (backplateLoaded && isEnabled() && selectedEnvironment.isBackplateImageEnabled())
        {
            return BackgroundMode.IMAGE;
        }
        else if (selectedEnvironment.isBackplateColorEnabled())
        {
            return BackgroundMode.COLOR;
        }
        else if (isEnvironmentMappingEnabled())
        {
            return BackgroundMode.ENVIRONMENT_MAP;
        }
        else
        {
            return BackgroundMode.NONE;
        }
    }

    @Override
    public final boolean isEnvironmentMappingEnabled()
    {
        return environmentMapLoaded && isEnabled() && getEnvironmentSettings().isEnvironmentImageEnabled();
    }

    @Override
    public final @NotNull Matrix4 getEnvironmentMapMatrix()
    {
        if (isEnabled())
        {
            double azimuth = getEnvironmentSettings().getEnvironmentRotation();
            return Matrix4.rotateY(Math.toRadians(azimuth));
        }
        else
        {
            return Matrix4.IDENTITY;
        }
    }

    @Override
    public final float getEnvironmentMapFilteringBias()
    {
        return isEnabled() ? (float)getEnvironmentSettings().getEnvironmentFilteringBias() : 0;
    }

    @Override
    public final float getEnvironmentRotation()
    {
        return isEnabled() ? (float)(getEnvironmentSettings().getEnvironmentRotation() * Math.PI / 180) : 0.0f;
    }

    @Override
    public final void setEnvironmentRotation(float environmentRotation)
    {
        if (isEnabled() && !getEnvironmentSettings().isLocked())
        {
            getEnvironmentSettings().setEnvironmentRotation(environmentRotation * 180 / Math.PI);
        }
    }

    @Override
    public final float getEnvironmentIntensity()
    {
        return isEnabled() ? (float)getEnvironmentSettings().getEnvironmentColorIntensity() : 0.0f;
    }

    @Override
    public final void setEnvironmentIntensity(float environmentIntensity)
    {
        if (isEnabled() && !getEnvironmentSettings().isLocked())
        {
            getEnvironmentSettings().setEnvironmentIntensity(environmentIntensity);
        }
    }

    @Override
    public final float getBackgroundIntensity()
    {
        return isEnabled() ? (float)getEnvironmentSettings().getBackgroundIntensity() : 0.0f;
    }

    @Override
    public final void setBackgroundIntensity(float backgroundIntensity)
    {
        if (isEnabled() && !getEnvironmentSettings().isLocked())
        {
            getEnvironmentSettings().setBackgroundIntensity(backgroundIntensity);
        }
    }

    @Override
    public final boolean isGroundPlaneEnabled()
    {
        return isEnabled() && getEnvironmentSettings().isGroundPlaneEnabled();
    }

    @Override
    public final @NotNull Vector3 getGroundPlaneColor()
    {
        if (isEnabled())
        {
            Color color = getEnvironmentSettings().getGroundPlaneCrolor();
            return new Vector3((float) color.getRed(), (float) color.getGreen(), (float) color.getBlue());
        }
        else
        {
            return new Vector3(1);
        }

    }

    @Override
    public final float getGroundPlaneHeight()
    {
        return isEnabled() ? (float)getEnvironmentSettings().getGroundPlaneHeight() : 0.0f;
    }

    @Override
    public final float getGroundPlaneSize()
    {
        return isEnabled() ? (float)getEnvironmentSettings().getGroundPlaneSize() : 1.0f;
    }

    protected final long getLastEnvironmentMapTime()
    {
        return lastEnvironmentMapTime;
    }

    protected final void setLastEnvironmentMapTime(long lastEnvironmentMapTime)
    {
        this.lastEnvironmentMapTime = lastEnvironmentMapTime;
    }

    protected final long getLastBackplateTime()
    {
        return lastBackplateTime;
    }

    protected final void setLastBackplateTime(long lastBackplateTime)
    {
        this.lastBackplateTime = lastBackplateTime;
    }
}
