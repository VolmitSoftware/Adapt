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

package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class AxeChop extends SimpleAdaptation<AxeChop.Config> {
  public static final Id ID = Id.adapt("axe/chop");
  private final Cooldowns cooldowns = cooldowns();


  public AxeChop() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_axe"));
    setInterval(6911);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_axe"))
        .key("challenge_axe_chop_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_axe"))
            .key("challenge_axe_chop_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("netherite_axe"))
        .key("challenge_axe_chop_one_swing")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_axe_chop_100", "axe.chop.trees-felled", 100, 400);
    registerMilestone("challenge_axe_chop_2500", "axe.chop.trees-felled", 2500, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, AxePreferences.CHOP_SNEAK, AxePreferences.WORK);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, level, 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownTime(getLevelPercent(level)) * 50D, 1), 2);
    // The chop breaks each log as the player, which already wears the axe one point.
    statLore(v, TextFormat.RED, "- ", getDamagePerBlock(getLevelPercent(level)) + 1, 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_AIR) {
      return;
    }

    if (e.hand() != null && e.hand() != Hand.MAIN_HAND) {
      return;
    }
    if ((action == InteractAction.RIGHT_CLICK_BLOCK && e.useBlock() == UseResult.DENY)
        || (action == InteractAction.RIGHT_CLICK_AIR && e.useItem() == UseResult.DENY)) {
      return;
    }

    PlayerRef p = e.player();
    if (action == InteractAction.RIGHT_CLICK_AIR && AdaptApi.scheduler().isRegionized()) {
      return;
    }
    if (preferenceEnabled(p, AxePreferences.CHOP_SNEAK) && !p.isSneaking()) {
      return;
    }

    BlockRef target = action == InteractAction.RIGHT_CLICK_BLOCK ? e.clickedBlock() : p.targetBlock(5);
    if (chops(p, target)) {
      e.setCancelled(true);
      fell(p, target);
    }
  }

  private boolean chops(PlayerRef p, @Nullable BlockRef target) {
    return target != null && cooldowns.isReady(p.uuid(), chopCooldownTicks(p) * 50L)
        && ItemKinds.isAxe(p.inventory().mainHand()) && hasActiveAdaptation(p) && canBlockBreak(p, target.location())
        && ItemKinds.isLog(target.state().type());
  }

  private void fell(PlayerRef p, BlockRef target) {
    BlockStateRef b = target.state();
    {
      Loc chopLoc = target.location().add(0.5D, 1.0D, 0.5D);
      AxeFidelity.cue(this, chopLoc, AxesDeclarations.CUE_CHOP, FxArgs.builder().id("block", b.type()).build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, () -> {
          GearRigs.stroke(BrushPath.CUT, this, chopLoc, Vec3.UP, 0.6D, 0.1D, GearRigs.ground(chopLoc.add(0D, -0.5D, 0D), GearRigs.DUST), 6, FxKind.AESTHETIC, p,
              GearRigs.FALLBACK);
          timeline(chopLoc, FxKind.AESTHETIC, p)
              .duration(4)
              .priority(FxPriority.GAMEPLAY)
              .cullRadius(24)
              .frame((fx, tick, progress) -> {
                if (tick == 0) {
                  fx.chord(Sounds.ITEM_AXE_STRIP, 1.25F, 0.6F, Sounds.ITEM_AXE_WAX_OFF, 0.4F, 1.4F);
                }
              })
              .start();
      });
      if (BreakWavePort.current().available()) {
        BlockRef top = AxeFelling.trunkTop(this, target, getRange(getActiveLevel(p)));
        List<BlockRef> column = new ArrayList<>();
        for (int y = Math.max(target.y(), top.y() - chopCount(p) + 1); y <= top.y(); y++) {
          column.add(target.world().blockAt(target.x(), y, target.z()));
        }
        p.setCooldown(p.inventory().mainHand().type(), chopCooldownTicks(p));
        cooldowns.mark(p.uuid());
        if (AxeFidelity.wave(p, column, Math.min(10, column.size() * 2), (BlockRef log) -> {
        }, () -> chop(p, target, b))) {
          return;
        }
      }
      chop(p, target, b);
    }
  }

  private void chop(PlayerRef p, BlockRef target, BlockStateRef b) {
    if (!p.isOnline() || !ItemKinds.isAxe(p.inventory().mainHand())) {
      return;
    }
    int logsChopped = 0;
    for (int i = 0; i < chopCount(p); i++) {
      if (AxeFelling.chopTop(this, target, getRange(getActiveLevel(p)), p)) {
        logsChopped++;
        p.setCooldown(p.inventory().mainHand().type(), chopCooldownTicks(p));
        damageHand(p, chopWear(p));
      }
    }
    if (logsChopped > 0) {
      cooldowns.mark(p.uuid(), chopCooldownTicks(p) * 50L);
      addStat(p, "axe.chop.trees-felled", 1);
      int felledLogs = logsChopped;
      int steps = Math.min(8, Math.max(3, felledLogs));
      Loc base = target.location().add(0.5D, 0.0D, 0.5D);
      FxAttach climb = Fx.attach(this, p, new FxCue(AxesDeclarations.CUE_CHOP_CLIMB, FxArgs.builder().vector("base", base.position())
          .number("height", felledLogs).integer("steps", steps).id("block", b.type()).build()), FxKind.AESTHETIC, p);
      if (climb.active()) {
        AdaptApi.scheduler().runEntity(p, climb::end, steps + 4L, climb::end);
      } else {
        timeline(base, FxKind.AESTHETIC, p)
            .duration(steps)
            .priority(FxPriority.TRANSITION)
            .cullRadius(24)
            .frame((fx, tick, progress) -> {
              fx.particle(Particles.blockCrack(b), 3, 0.0D, progress * felledLogs, 0.0D, 0.15D, 0.02D);
              if ((tick & 1) == 0) {
                fx.sound(Sounds.ITEM_AXE_STRIP, 0.6F, (float) (0.9D + (0.5D * progress)));
              }
            })
            .start();
      }
      if (logsChopped >= getConfig().maxLevel && grantOnce(p, "challenge_axe_chop_one_swing")) {
        cue(p.location().add(0.0D, 1.0D, 0.0D), new FxCue(AxesDeclarations.CUE_TROPHY,
                FxArgs.builder().id("block", b.type()).build()),
            FxPriority.TRANSITION, FxKind.AESTHETIC, p,
            (FxEmitter fallback) -> fallback
                .column(Particles.TOTEM, 20, 2.0D)
                .chord(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.7F, 1.0F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.6F));
      }
    }
  }

  private int chopCount(PlayerRef p) {
    return Math.max(1, (int) Math.floor(getActiveLevel(p) * preference(p, AxePreferences.WORK).multiplier()));
  }

  private int chopCooldownTicks(PlayerRef p) {
    return masterworked(p) ? 0 : getCooldownTime(getLearnedLevelPercent(p));
  }

  private int chopWear(PlayerRef p) {
    return masterworked(p) ? 0 : getDamagePerBlock(getLearnedLevelPercent(p));
  }

  private int getRange(int level) {
    return level * getConfig().rangeLevelMultiplier;
  }

  private int getCooldownTime(double levelPercent) {
    return (int) (getConfig().cooldownTicksBase + (getConfig().cooldownTicksInverseLevelMultiplier * ((1D - levelPercent))));
  }

  private int getDamagePerBlock(double levelPercent) {
    return (int) (getConfig().damagePerBlockBase + (getConfig().damagePerBlockInverseLevelMultiplier * ((1D - levelPercent))));
  }

  @ConfigDescription("Chop down trees by right-clicking the base log.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Range Level Multiplier for the Axe Chop adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int rangeLevelMultiplier = 5;
    @ConfigDoc(value = "Controls Cooldown Ticks Base for the Axe Chop adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksBase = 15;
    @ConfigDoc(value = "Controls Cooldown Ticks Inverse Level Multiplier for the Axe Chop adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksInverseLevelMultiplier = 16;
    @ConfigDoc(value = "Controls Damage Per Block Base for the Axe Chop adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damagePerBlockBase = 1;
    @ConfigDoc(value = "Controls Damage Per Block Inverse Level Multiplier for the Axe Chop adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damagePerBlockInverseLevelMultiplier = 4;

    public Config() {
      initialCost = 3;
      baseCost = 5;
      costFactor = 0.6;
    }
  }
}
