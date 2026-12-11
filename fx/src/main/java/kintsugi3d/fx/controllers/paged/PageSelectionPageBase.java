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

import javafx.fxml.FXMLLoader;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map.Entry;

public abstract class PageSelectionPageBase<T, ControllerType extends PageSelectionPageController<T>>
    extends PageBase<T, T, ControllerType> implements PageSelectionPage<T>
{
    private String prompt = "Select an option:";

    /**
     * LinkedHashMap implementation used to ensure that choices stay in order.
     */
    private final HashMap<String, Page<? super T, ?>> choicePages = new LinkedHashMap<>(4);

    PageSelectionPageBase(FXMLLoader loader)
    {
        super(loader);
    }

    @Override
    public final String getPrompt()
    {
        return prompt;
    }

    @Override
    public final void setPrompt(String prompt)
    {
        this.prompt = prompt;
    }

    @Override
    public final void initController()
    {
        getController().setPage(this);
        getController().initPage();
    }

    @Override
    public final Page<? super T, ?> getChoicePage(String choiceLabel)
    {
        return choicePages.get(choiceLabel);
    }

    @Override
    public final void addChoice(String choiceLabel, @NotNull Page<? super T, ?> page)
    {
        choicePages.put(choiceLabel, page);

        if (page.getPrevPage() == null)
        {
            // set default link back (useful for fallback pages which weren't accessed via next button)
            page.setPrevPage(this);
        }
    }

    @Override
    public final void selectChoice(String choiceLabel)
    {
        setNextPage(getChoicePage(choiceLabel));
    }

    @Override
    public final @NotNull Collection<Entry<String, Page<? super T, ?>>> getChoices()
    {
        return Collections.unmodifiableSet(choicePages.entrySet());
    }
}
