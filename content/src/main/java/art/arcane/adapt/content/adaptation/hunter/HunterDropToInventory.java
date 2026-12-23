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

package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

public class HunterDropToInventory extends SimpleAdaptation<HunterDropToInventory.Config> {
  public static final Id ID = Id.adapt("hunter/drop_to_inventory");
  private final Cooldowns catchFx = cooldowns();

  public HunterDropToInventory() {
    super(ID);
    registerConfiguration(HunterDropToInventory.Config.class);
    setIcon(Id.minecraft("trapped_chest"));
    setInterval(18440);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("chest"))
        .key("challenge_hunter_dti_10k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_hunter_dti_10k", "hunter.drop-to-inv.items-caught", 10000, 500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, HunterPreferences.BLOCK_DROPS, HunterPreferences.MOB_DROPS, HunterPreferences.ITEMS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GRAY + Text.key("adapt.hunter.drop_to_inventory.lore1").resolve());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDropItemEvent e) {
    PlayerRef p = e.player();
    Loc blockLocation = e.block().location();
    if (!preferenceEnabled(p, HunterPreferences.BLOCK_DROPS) || resolveInteractContext(p, blockLocation, null, true) == null
        || !canBlockBreak(p, blockLocation)) {
      return;
    }

    if (catchesBlockDrops(p)) {
      List<ItemEntityRef> items = new ArrayList<>(e.items());
      int caught = 0;
      for (ItemEntityRef i : items) {
        if (!preference(p, HunterPreferences.ITEMS).accepts(i.item().type())) {
          continue;
        }
        ItemRef stack = i.item().copy();
        int remaining = p.inventory().remainingAfterAdd(stack);
        if (!ProtectionProbes.attemptBlockDropPickup(p, i, remaining, blockLocation) || i.isDead()) {
          continue;
        }
        stack = i.item().copy();
        if (!e.items().remove(i)) {
          continue;
        }
        HunterFidelity.flyTo(stack, e.block().center(), p);
        dropLeftovers(p, p.inventory().addItem(stack));
        caught++;
      }
      if (caught > 0) {
        addStat(p, "hunter.drop-to-inv.items-caught", caught);
        emitCatch(p, e.block().center(), caught);
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDeathEvent e) {
    LivingRef k = e.entity();
    PlayerRef p = e.killer();
    if (p == null || GolemKillCredit.isGolemKill(k)) {
      return;
    }
    if (!preferenceEnabled(p, HunterPreferences.MOB_DROPS) || k instanceof PlayerRef || getActiveDamageLevel(p, k) <= 0) {
      return;
    }
    if (!p.isFakePlayer()) {
      int itemCount = 0;
      Iterator<ItemRef> drops = e.drops().iterator();
      while (drops.hasNext()) {
        ItemRef item = drops.next();
        if (!preference(p, HunterPreferences.ITEMS).accepts(item.type())) {
          continue;
        }
        HunterFidelity.flyTo(item, k.location().add(0, k.height() * 0.5D, 0), p);
        dropLeftovers(p, p.inventory().addItem(item));
        drops.remove();
        itemCount++;
      }
      if (itemCount > 0) {
        addStat(p, "hunter.drop-to-inv.items-caught", itemCount);
        emitCatch(p, k.location(), itemCount);
      }
    }
  }

  /** A sword catches block drops; masterworked, any weapon does. */
  private boolean catchesBlockDrops(PlayerRef p) {
    ItemRef hand = p.inventory().mainHand();
    if (ItemKinds.isSword(hand)) {
      return true;
    }
    return masterworked(p) && (ItemKinds.isAxe(hand) || ItemKinds.isTrident(hand) || ItemKinds.isSpear(hand)
        || ItemKinds.isMace(hand) || ItemKinds.isRanged(hand));
  }

  private static void dropLeftovers(PlayerRef p, List<ItemRef> leftovers) {
    if (leftovers == null) {
      return;
    }
    for (ItemRef leftover : leftovers) {
      p.world().dropItem(p.location().position(), leftover);
    }
  }

  private void emitCatch(PlayerRef p, Loc origin, int itemCount) {
    UUID id = p.uuid();
    if (!catchFx.isReady(id, 150L)) {
      return;
    }
    catchFx.mark(id);

    Loc to = p.location().add(0, 1.0D, 0);
    cue(origin, new FxCue(HunterFidelity.CUE_DROP_CATCH, FxArgs.builder().vector("to", to.position()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, p, (FxEmitter emitter) -> {
      Looks.tetherRig(this, origin, to, 6, Rgb.of(0x8FE6F0), FxKind.AESTHETIC, p);
      emitter.particle(Particles.WAX_ON, 4, 0, 0.2D, 0, 0.15D, 0)
          .chord(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4F, 1.4F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.35F, 1.8F);
    });

    if (itemCount < 6) {
      return;
    }
    FxAttach haul = Fx.attach(this, p, FxCue.of(HunterFidelity.CUE_DROP_HAUL), FxKind.AESTHETIC, p);
    if (haul.active()) {
      AdaptApi.scheduler().runEntity(p, haul::end, 8);
    } else {
      Looks.gatherUncued(this, p.location(), 0.6D, 1.6D, 8, Rgb.of(0x8FE6F0), FxKind.AESTHETIC, p);
      fx(p.location(), FxPriority.AMBIENT, FxKind.AESTHETIC, p).sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6F, 1.05F);
    }

  }


  @ConfigDescription("Mob and block drops teleport directly into your inventory.")
  protected static class Config extends AdaptationConfig {
    public Config() {
      initialCost = 1;
      baseCost = 1;
      costFactor = 1;
      maxLevel = 1;
    }
  }
}
