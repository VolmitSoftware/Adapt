/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.engine.potion;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.platform.item.ItemRef;
import org.bukkit.block.Block;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public final class AdaptBrewCompleteEvent extends Event {
  private static final HandlerList HANDLERS = new HandlerList();

  private final Block block;
  private final BrewingRecipe recipe;
  private final UUID brewerId;
  private final int brewedPotions;
  private final ItemRef ingredient;

  public AdaptBrewCompleteEvent(Block block, BrewingRecipe recipe, UUID brewerId, int brewedPotions) {
    this(block, recipe, brewerId, brewedPotions, null);
  }

  public AdaptBrewCompleteEvent(Block block, BrewingRecipe recipe, UUID brewerId, int brewedPotions,
                                @Nullable ItemRef ingredient) {
    this.block = block;
    this.recipe = recipe;
    this.brewerId = brewerId;
    this.brewedPotions = brewedPotions;
    this.ingredient = ingredient == null ? null : ingredient.copy();
  }

  /** A copy of the single ingredient consumed by this brew, or null for a report without that information. */
  public @Nullable ItemRef getIngredient() {
    return ingredient == null ? null : ingredient.copy();
  }

  public Block getBlock() {
    return block;
  }

  public BrewingRecipe getRecipe() {
    return recipe;
  }

  public UUID getBrewerId() {
    return brewerId;
  }

  public int getBrewedPotions() {
    return brewedPotions;
  }

  @Override
  public @NotNull HandlerList getHandlers() {
    return HANDLERS;
  }

  public static @NotNull HandlerList getHandlerList() {
    return HANDLERS;
  }
}
