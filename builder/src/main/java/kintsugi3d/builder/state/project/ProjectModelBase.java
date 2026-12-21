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

package kintsugi3d.builder.state.project;

import kintsugi3d.builder.io.XMLHelper;
import org.jetbrains.annotations.NotNull;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.ParserConfigurationException;
import java.io.File;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Base class that primarily handles serialization in a UI-agnostic manner (no JavaFX coupling)
 * The camera / environment / lights / object pose exist here primarily for serialization purposes
 * (saving and loading from the project file).
 * They will also typically be bound to the JavaFX frontend to ensure that they are constantly synchronized.
 * For typical 3D manipulation use cases (interaction between 3D backend and JavaFX frontend),
 * the CameraModel / LightingModel / EnvironmentModel / ObjectModel instances  accessible through Global.state() should be used instead.
 * @param <CameraType>
 * @param <EnvironmentType>
 * @param <LightGroupType>
 * @param <LightType>
 * @param <ObjectPoseType>
 */
public abstract class ProjectModelBase<
    CameraType extends SerializableCameraSettings, EnvironmentType extends SerializableEnvironmentSettings,
    LightGroupType extends SerializableLightGroupSettings<LightType>, LightType extends SerializableLightSettings,
    ObjectPoseType extends SerializableObjectPoseSettings>
    implements ProjectModel
{
    protected static final String NULL_PROJECT_NAME = "No Project";

    private static final boolean USE_STARTING_MAP = false;

    private final EnvironmentType noEnvironment = SerializableEnvironmentSettings.createNoEnvironment(this::constructEnvironmentSetting);

    protected abstract List<CameraType> getCameraList();

    protected abstract List<EnvironmentType> getEnvironmentList();

    protected abstract List<LightGroupType> getLightGroupList();

    protected abstract List<ObjectPoseType> getObjectPoseList();

    private void populateWithDefaults()
    {
        // Camera
        CameraType freeCam = constructCameraSetting();
        freeCam.setName("Free Camera");
        getCameraList().add(freeCam);

        // Environment and lights
        List<EnvironmentType> environmentList = getEnvironmentList();
        environmentList.add(noEnvironment);

        LightGroupType lightGroup = constructLightGroupSetting();
        getLightGroupList().add(lightGroup);

        if (USE_STARTING_MAP)
        {
            EnvironmentType startingMap = constructEnvironmentSetting();
            startingMap.setName("Environment 1");
            environmentList.add(startingMap);
        }
        else
        {
            // Default spotlight if no environment map.
            lightGroup.addLight();
        }

        // Object pose
        ObjectPoseType defaultPose = constructObjectPoseSetting();
        List<ObjectPoseType> objectPoseList = getObjectPoseList();
        objectPoseList.add(defaultPose);
    }

    @Override
    public final void reset(@NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        //noinspection ErrorNotRethrown
        try
        {
            resetSynchronous();
        }
        catch (RuntimeException|AssertionError e)
        {
            errorCallback.accept(e);
            return;
        }

        finishedCallback.run();
    }

    @Override
    public final void resetQuiet()
    {
        reset(() -> {}, e -> {});
    }

    public final void resetSynchronous()
    {
        synchronized (getCameraList())
        {
            getCameraList().clear();
        }

        synchronized (getEnvironmentList())
        {
            getEnvironmentList().clear();
        }

        synchronized (getLightGroupList())
        {
            getLightGroupList().clear();
        }

        synchronized (getObjectPoseList())
        {
            getObjectPoseList().clear();
        }

        setColorCheckerFile(null);

        // Reinitialize to defaults.
        populateWithDefaults();
    }

    @Override
    public final void parseXMLDocument(@NotNull Document document, @NotNull Runnable finishedCallback, @NotNull Consumer<Throwable> errorCallback)
    {
        try
        {
            Node cameraListNode = document.getElementsByTagName("CameraList").item(0);
            if (cameraListNode != null)
            {
                NodeList cameraNodes = cameraListNode.getChildNodes();

                synchronized (getCameraList())
                {
                    getCameraList().clear();
                    for (int i = 0; i < cameraNodes.getLength(); i++)
                    {
                        Node cameraNode = cameraNodes.item(i);
                        if (cameraNode instanceof Element)
                        {
                            getCameraList().add(SerializableCameraSettings.fromDOMElement(
                                (Element) cameraNode, this::constructCameraSetting));
                        }
                    }
                }
            }
            else
            {
                synchronized (getCameraList())
                {
                    getCameraList().clear();
                }
            }

            Node environmentListNode = document.getElementsByTagName("EnvironmentList").item(0);
            if (environmentListNode != null)
            {
                NodeList environmentNodes = environmentListNode.getChildNodes();

                synchronized (getEnvironmentList())
                {
                    getEnvironmentList().clear();
                    getEnvironmentList().add(noEnvironment);

                    for (int i = 0; i < environmentNodes.getLength(); i++)
                    {
                        Node environmentNode = environmentNodes.item(i);
                        if (environmentNode instanceof Element)
                        {
                            getEnvironmentList().add(SerializableEnvironmentSettings.fromDOMElement(
                                (Element) environmentNode, this::constructEnvironmentSetting));
                        }
                    }
                }
            }
            else
            {
                synchronized (getEnvironmentList())
                {
                    getEnvironmentList().clear();
                    getEnvironmentList().add(noEnvironment);
                }
            }

            Node lightGroupListNode = document.getElementsByTagName("LightGroupList").item(0);
            if (lightGroupListNode != null)
            {
                NodeList lightGroupNodes = lightGroupListNode.getChildNodes();

                synchronized (getLightGroupList())
                {
                    getLightGroupList().clear();
                    for (int i = 0; i < lightGroupNodes.getLength(); i++)
                    {
                        Node lightGroupNode = lightGroupNodes.item(i);
                        if (lightGroupNode instanceof Element)
                        {
                            getLightGroupList().add(SerializableLightGroupSettings.fromDOMElement(
                                (Element) lightGroupNode, this::constructLightGroupSetting));
                        }
                    }
                }
            }
            else
            {
                synchronized (getLightGroupList())
                {
                    getLightGroupList().clear();
                }
            }

            Node objectPoseListNode = document.getElementsByTagName("ObjectPoseList").item(0);
            if (objectPoseListNode != null)
            {
                NodeList objectPoseNodes = objectPoseListNode.getChildNodes();

                synchronized (getObjectPoseList())
                {
                    getObjectPoseList().clear();
                    for (int i = 0; i < objectPoseNodes.getLength(); i++)
                    {
                        Node objectPoseNode = objectPoseNodes.item(i);
                        if (objectPoseNode instanceof Element)
                        {
                            getObjectPoseList().add(SerializableObjectPoseSettings.fromDOMElement(
                                (Element) objectPoseNode, this::constructObjectPoseSetting));
                        }
                    }
                }
            }
            else
            {
                synchronized (getObjectPoseList())
                {
                    getObjectPoseList().clear();
                }
            }

            Node colorPickerImageNode = document.getElementsByTagName("ColorCheckerFile").item(0);
            if (colorPickerImageNode != null)
            {
                setColorCheckerFile(new File(colorPickerImageNode.getTextContent()));
            }
            else
            {
                setColorCheckerFile(null);
            }

            finishedCallback.run();
        }
        catch (@SuppressWarnings("OverlyBroadCatchBlock") RuntimeException e)
        {
            error("An error occurred while parsing the project file.", e);

            resetSynchronous(); // Make sure that the project model is in a valid state as a postcondition of this method.

            errorCallback.accept(e);
        }
    }

    @Override
    public final @NotNull Document toXMLDocument() throws ParserConfigurationException
    {
        Document document = XMLHelper.getDocumentBuilder().newDocument();
        Element rootElement = document.createElement("Project");
        document.appendChild(rootElement);

        synchronized (getCameraList())
        {
            Element cameraListElement = document.createElement("CameraList");
            rootElement.appendChild(cameraListElement);

            for (SerializableCameraSettings camera : getCameraList())
            {
                cameraListElement.appendChild(camera.toDOMElement(document));
            }
        }

        synchronized (getEnvironmentList())
        {
            Element environmentListElement = document.createElement("EnvironmentList");
            rootElement.appendChild(environmentListElement);

            for (SerializableEnvironmentSettings environment : getEnvironmentList())
            {
                if (!Objects.equals(environment, noEnvironment))
                {
                    environmentListElement.appendChild(environment.toDOMElement(document));
                }
            }
        }

        synchronized (getLightGroupList())
        {
            Element lightGroupListElement = document.createElement("LightGroupList");
            rootElement.appendChild(lightGroupListElement);

            for (SerializableLightGroupSettings<LightType> lightGroup : getLightGroupList())
            {
                lightGroupListElement.appendChild(lightGroup.toDOMElement(document));
            }
        }

        synchronized (getObjectPoseList())
        {
            Element objectPoseListElement = document.createElement("ObjectPoseList");
            rootElement.appendChild(objectPoseListElement);

            for (SerializableObjectPoseSettings objectPose : getObjectPoseList())
            {
                objectPoseListElement.appendChild(objectPose.toDOMElement(document));
            }
        }

        if (getColorCheckerFile() != null)
        {
            Element colorPickerImageElement = document.createElement("ColorCheckerFile");
            colorPickerImageElement.setTextContent(getColorCheckerFile().getPath());
            rootElement.appendChild(colorPickerImageElement);
        }

        return document;
    }

    protected abstract CameraType constructCameraSetting();
    protected abstract EnvironmentType constructEnvironmentSetting();
    protected abstract LightGroupType constructLightGroupSetting();
    protected abstract ObjectPoseType constructObjectPoseSetting();

    public final @NotNull EnvironmentType getNoEnvironment()
    {
        return noEnvironment;
    }
}
