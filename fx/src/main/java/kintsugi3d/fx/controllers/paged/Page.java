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

package kintsugi3d.fx.controllers.paged;

import javafx.beans.binding.ObjectExpression;
import javafx.scene.Parent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public interface Page<InType, OutType>
{
    PageController<? super InType> getController();
    Parent getRoot();

    void initController();

    @Nullable Page<?, ? extends InType> getPrevPage();
    boolean hasPrevPage();
    void setPrevPage(@Nullable Page<?, ? extends InType> page);

    ObjectExpression<? extends Page<? super OutType, ?>> getNextPageObservable();
    Page<? super OutType, ?> getNextPage();
    boolean hasNextPage();
    void setNextPage(@Nullable Page<? super OutType, ?> page);

    boolean isNextPageEnabled();

    /**
     * To be used by controllers to dynamically change whether the next page is used, or the flow ends here.
     * @param enabled
     */
    void setNextPageEnabled(boolean enabled);

    Map<String, Page<? super OutType, ?>> getFallbackPages();
    boolean hasFallbackPage();
    void addFallbackPage(String fallbackName, Page<? super OutType, ?> page);

    void linkBackFromNextPage();

    void receiveData(@Nullable InType data);
    @Nullable OutType getOutData();

    void sendOutData();
}
