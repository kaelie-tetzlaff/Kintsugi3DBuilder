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

package kintsugi3d.builder.rendering;

import java.util.function.Consumer;

/**
 * Callback overloads require non-null callbacks and run on the request execution thread, except rejection callbacks,
 * which run on the thread that rejects the request. Cancellation and blocked requests are reported to the error callback.
 * Exceptions thrown by callbacks are logged.
 * Clearing the queue discards pending requests and invokes the error callback to indicate that the request was not successfully completed.
 * Finished callbacks will always run on the graphics thread; no guarantees are made about which thread error callbacks run on
 * (in the event of cancellation, it typically runs on the thread that triggered the cancellation).
 */
public interface GraphicsRequestQueue
{
    boolean hasBlockingRequest();

    boolean isEmpty();

    void addRequestAddedListener(Runnable listener);

    void addBackgroundImageBasedGraphicsRequest(ImageBasedGraphicsRequest request);

    void addBackgroundImageBasedGraphicsRequest(ImageBasedGraphicsRequest request, Runnable finishedCallback, Consumer<Throwable> errorCallback);

    boolean addImageBasedGraphicsRequest(ImageBasedGraphicsRequest request);

    boolean addImageBasedGraphicsRequest(ImageBasedGraphicsRequest request, Runnable finishedCallback, Consumer<Throwable> errorCallback);

    void addBackgroundTextureReplacementGraphicsRequest(TextureReplacementGraphicsRequest request);

    void addBackgroundTextureReplacementGraphicsRequest(TextureReplacementGraphicsRequest request, Runnable finishedCallback, Consumer<Throwable> errorCallback);

    boolean addTextureReplacementGraphicsRequest(TextureReplacementGraphicsRequest request);

    boolean addTextureReplacementGraphicsRequest(TextureReplacementGraphicsRequest request, Runnable finishedCallback, Consumer<Throwable> errorCallback);

    void addBackgroundGraphicsRequest(GraphicsRequest request);

    void addBackgroundGraphicsRequest(GraphicsRequest request, Runnable finishedCallback, Consumer<Throwable> errorCallback);

    boolean addGraphicsRequest(ProgressMonitoredGraphicsRequest request);

    boolean addGraphicsRequest(ProgressMonitoredGraphicsRequest request, Runnable finishedCallback, Consumer<Throwable> errorCallback);

    void clear();
}
