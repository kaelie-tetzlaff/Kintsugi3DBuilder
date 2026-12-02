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

package kintsugi3d.builder.state;

import java.io.File;
import java.util.Map;
import java.util.function.Consumer;

public interface CacheModel
{
    double BYTES_TO_GB = 1.0 / (1024.0 * 1024.0 * 1024.0);

    /**
     *
     * @return Cache size, in bytes, or -1 if uninitialized
     */
    long getCacheSizeBytes();

    /**
     *
     * @return Cache size, in gigabytes
     */
    double getCacheSizeGB();

    /**
     * Gets mapping from project IDs to their corresponding cache sizes, in bytes.
     * @return
     */
    Map<String, Long> getProjectSizes();

    boolean isCacheSizeCalcInProgress();

    /**
     * Requests that the cache size be recalculated without any callback.
     * If a request is already running when this method is invoked, another request will not be started.
     */
    void requestCacheSizeRefresh();

    /**
     * Requests that the cache size be recalculated without any callback.
     * @param forceNewRefresh Whether or not to start another request if another request is already running when this method is invoked.
     */
    void requestCacheSizeRefresh(boolean forceNewRefresh);

    void requestClearCache();

    void requestCleanUpBothCaches(Map<File, Consumer<File[]>> deleteMethods);

}
