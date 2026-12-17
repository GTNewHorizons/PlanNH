package com.sbancuz.plannh.data.serialization;

import java.lang.reflect.Type;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.sbancuz.plannh.PlanNH;

import codechicken.nei.recipe.Recipe;

public class RecipeIdAdapter implements JsonSerializer<Recipe.RecipeId>, JsonDeserializer<Recipe.RecipeId> {

    @Override
    public Recipe.RecipeId deserialize(final JsonElement json, final Type typeOfT,
        final JsonDeserializationContext context) throws JsonParseException {
        final Recipe.RecipeId recipeId = Recipe.RecipeId.of(json.getAsJsonObject());
        if (recipeId.getResult() != null && !recipeId.getIngredients()
            .isEmpty()) return recipeId;

        PlanNH.LOG.warn("recipe_id.incomplete saved={}", json);
        return new IncompleteRecipeId(recipeId, json.getAsJsonObject());
    }

    @Override
    public JsonElement serialize(final Recipe.RecipeId src, final Type typeOfSrc,
        final JsonSerializationContext context) {
        return src.toJsonObject();
    }

    /**
     * NEI drops all ingredients of a recipe id when one of them can't load, such as an item of a removed mod. A save
     * without the dropped ingredients would leave the recipe unresolved after the item is back.
     */
    private static final class IncompleteRecipeId extends Recipe.RecipeId {

        private final JsonObject savedJson;

        private IncompleteRecipeId(final Recipe.RecipeId loaded, final JsonObject savedJson) {
            super(loaded.getResult(), loaded.getHandlerName(), loaded.getIngredients());
            this.savedJson = savedJson;
        }

        @Override
        public JsonObject toJsonObject() {
            return savedJson;
        }
    }
}
