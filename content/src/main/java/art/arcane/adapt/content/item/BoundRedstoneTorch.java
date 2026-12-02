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

package art.arcane.adapt.content.item;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.VanillaUse;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.TooltipPart;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class BoundRedstoneTorch {
  private static final Id REDSTONE_TORCH = Id.minecraft("redstone_torch");
  public static final CustomItem.Definition<Data> ITEM = CustomItem.builder(Id.adapt("bound_redstone_torch"),
          REDSTONE_TORCH, StoredJson.codec(BoundRedstoneTorch::encode, BoundRedstoneTorch::decode), new Data(null, null))
      .storedUnder(Id.adapt("1798296241"))
      .recognisedBy(BoundRedstoneTorch::isBindableItem)
      .allow(VanillaUse.USE)
      .ownCooldownGroup()
      .build();
  private static final StoredItem<Data> STORED = new StoredItem<>(ITEM, BoundRedstoneTorch::applyMeta,
      BoundRedstoneTorch::applyLore);

  private BoundRedstoneTorch() {
  }

  public static Data getBinding(ItemRef stack) {
    return STORED.read(stack);
  }

  public static boolean hasItemData(ItemRef stack) {
    return STORED.has(stack);
  }

  public static void setData(ItemRef item, Loc target, BlockFace face) {
    STORED.replace(item, new Data(target, face));
  }

  public static ItemRef withData(Loc target, BlockFace face) {
    return STORED.create(new Data(target, face));
  }

  public static ItemRef create(Data data) {
    return STORED.create(data);
  }

  public static boolean isBindableItem(ItemRef item) {
    return STORED.has(item);
  }

  public static boolean ensureCooldownGroup(ItemRef stack) {
    return STORED.ensureCooldownGroup(stack);
  }

  private static void applyLore(Data data, List<String> lore) {
    lore.add(TextFormat.WHITE + Text.key("adapt.items.bound_redstone_torch.name").resolve());
    Loc target = data.getLocation();
    lore.add(TextFormat.GRAY + (target == null ? Text.key("adapt.items.bound_redstone_torch.unlinked")
        : Text.key("adapt.items.bound_redstone_torch.linked")
            .with("x", target.blockX()).with("y", target.blockY()).with("z", target.blockZ())).resolve());
  }

  private static void applyMeta(Data data, ItemRef item) {
    item.setEnchantment(Id.minecraft("binding_curse"), 10);
    item.hideTooltip(TooltipPart.ATTRIBUTES);
    item.hideTooltip(TooltipPart.ENCHANTMENTS);
    item.hideTooltip(TooltipPart.DYE);
    item.setDisplayName(Text.key("adapt.items.bound_redstone_torch.name").resolve());
  }

  static Map<String, Object> encode(Data data) {
    Map<String, Object> object = StoredJson.object();
    object.put("location", StoredJson.locationJson(data.getLocation()));
    object.put("face", data.getFace() == null ? null : data.getFace().name());
    return object;
  }

  static Data decode(Map<String, Object> object) {
    return new Data(StoredJson.location(object.get("location")), face(StoredJson.string(object, "face")));
  }

  private static BlockFace face(String name) {
    if (name == null) {
      return null;
    }
    try {
      return BlockFace.valueOf(name);
    } catch (IllegalArgumentException unknown) {
      return null;
    }
  }

  public static class Data {
    private Loc location;
    private BlockFace face;

    public Data(Loc location, BlockFace face) {
      this.location = location;
      this.face = face;
    }

    public Loc getLocation() {
      return location;
    }

    public void setLocation(Loc location) {
      this.location = location;
    }

    public BlockFace getFace() {
      return face;
    }

    public void setFace(BlockFace face) {
      this.face = face;
    }

    @Override
    public boolean equals(Object o) {
      return o == this || o instanceof Data other
          && Objects.equals(location, other.location)
          && Objects.equals(face, other.face);
    }

    @Override
    public int hashCode() {
      return Objects.hash(location, face);
    }

    @Override
    public String toString() {
      return "BoundRedstoneTorch.Data(location=" + location + ", face=" + face + ")";
    }
  }
}
