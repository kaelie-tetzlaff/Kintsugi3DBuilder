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

package kintsugi3d.fx.controllers.sidebar;

import javafx.collections.transformation.FilteredList;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class SearchableListView<T> extends SearchableView
{
    private final @NotNull ListView<T> listView;
    private List<T> backup;

    private SearchableListView(@NotNull ListView<T> listView, @NotNull TextField searchTextField, @Nullable CheckBox regexMode)
    {
        super(searchTextField, regexMode);
        this.listView = listView;
    }

    public static <T> @NotNull SearchableListView<T> createUnboundInstance(@NotNull ListView<T> viewList, @NotNull TextField searchTxtField)
    {
        return new SearchableListView<>(viewList, searchTxtField, null);
    }

    public static <T> @NotNull SearchableListView<T> createUnboundInstance(@NotNull ListView<T> viewList, @NotNull TextField searchTxtField, CheckBox regexMode)
    {
        return new SearchableListView<>(viewList, searchTxtField, regexMode);
    }

    @Override
    public @NotNull SearchableView bind()
    {
        backup = new ArrayList<>(listView.getItems());

        getSearchTextInput().textProperty().addListener((obs, oldText, newText)-> updateView());

        CheckBox regexMode = getRegexMode();
        if (regexMode != null)
        {
            regexMode.selectedProperty().addListener((obs, oldVal, newVal)-> updateView());
        }

        return this;
    }

    @Override
    protected void updateView() {

        listView.getItems().clear();
        listView.getItems().addAll(backup);

        String searchTxt = getSearchTextInput().getText().strip();
        if (searchTxt.isBlank())
        {
            return;
        }

        FilteredList<T> filteredItems = getFilteredItems(searchTxt);


        for (T item : backup)
        {
            if (!filteredItems.contains(item))
            {
                listView.getItems().remove(item);
            }
        }

    }

    private @NotNull FilteredList<T> getFilteredItems(@NotNull String searchTxt)
    {
        FilteredList<T> filteredItems = new FilteredList<>(listView.getItems(), visibility->true);

        filteredItems.setPredicate(item ->
        {
            String itemName = item.toString();

            CheckBox regexMode = getRegexMode();
            if (regexMode != null && regexMode.isSelected())
            {
                return itemName.matches(String.format(".*%s.*", searchTxt));
            }
            else
            {
                return itemName.contains(searchTxt);
            }
        });

        return filteredItems;
    }
}
