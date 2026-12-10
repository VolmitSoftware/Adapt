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

package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.WindowLook;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

public class RiftEnderchest extends SimpleAdaptation<RiftEnderchest.Config> {
  public static final Id ID = Id.adapt("rift/enderchest");
  public static final PlayerPreference<Gesture> GESTURE = PlayerPreference.of("gesture", Gesture.class, Gesture.CURRENT, List.of(
          new PlayerPreference.Choice<>(Gesture.CURRENT, Text.key("adapt.riftenderchest.preferences.preference_gesture_current"), Id.minecraft("ender_chest"), 1),
          new PlayerPreference.Choice<>(Gesture.LEFT, Text.key("adapt.riftenderchest.preferences.preference_gesture_left"), Id.minecraft("arrow"), 1),
          new PlayerPreference.Choice<>(Gesture.RIGHT_AIR, Text.key("adapt.riftenderchest.preferences.preference_gesture_right_air"), Id.minecraft("feather"), 1))).labelled(Text.key("adapt.riftenderchest.preferences.preference_gesture"));
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.riftenderchest.preferences.preference_sneak"), CommonPreferences.Toggle.OFF);
  private static final Id ENDER_CHEST = Id.minecraft("ender_chest");
  private static final String TITLE = "adapt.window.ender_chest";
  private static final int COOLDOWN_TICKS = 100;

  public RiftEnderchest() {
    super(ID);
    setLocalizationKey("adapt.rift.chest");
    setIcon(Id.minecraft("ender_chest"));
    setInterval(9248);
    registerConfiguration(Config.class);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ender_chest"))
        .key("challenge_rift_enderchest_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_rift_enderchest_200", "rift.enderchest.opens", 200, 300);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, GESTURE, SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(COOLDOWN_TICKS * 50D, 0), 1);
  }

  @Handle
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.LEFT_CLICK_AIR && action != InteractAction.LEFT_CLICK_BLOCK) {
      return;
    }

    if (e.hand() != Hand.MAIN_HAND) {
      return;
    }

    PlayerRef p = e.player();
    if (action == InteractAction.LEFT_CLICK_AIR && p.isSneaking() && p.inventory().mainHand().type().isAir()
        && masterworked(p) && hasActiveAdaptation(p)) {
      openChest(p);
      return;
    }
    Gesture gesture = preference(p, GESTURE);
    if ((preferenceEnabled(p, SNEAK) && !p.isSneaking())
        || (gesture == Gesture.LEFT && action == InteractAction.RIGHT_CLICK_AIR)
        || (gesture == Gesture.RIGHT_AIR && action != InteractAction.RIGHT_CLICK_AIR)) {
      return;
    }
    ItemRef hand = p.inventory().mainHand();
    if (!hand.type().equals(ENDER_CHEST)) {
      return;
    }
    if (hasActiveAdaptation(p) && !openChest(p)) {
      e.setCancelled(true);
    }
  }

  /** Opens the ender chest unless it is cooling down; false when it is. */
  private boolean openChest(PlayerRef p) {
    if (p.hasCooldown(ENDER_CHEST)) {
      cue(p.eyeLocation(), FxCue.of(RiftCues.POCKET), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p,
          (FxEmitter cueFx) -> cueFx
          .burst(Particles.SMOKE, 2, 0.15)
          .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.5f, 0.6f));
      return false;
    }

    p.setCooldown(ENDER_CHEST, COOLDOWN_TICKS);
    HudStatus.cooldown(p, this, COOLDOWN_TICKS * 50L);
    if (getActiveSiblingLevel(p, Id.adapt("rift/resist")) > 0) {
      RiftResist.riftResistStackAdd(this, p, 10, 2);
    }
    open(this, p);
    addStat(p, "rift.enderchest.opens", 1);
    return true;
  }

  /** Opens the player's ender chest where they stand, with the rift swirl. */
  public static void open(Adaptation<?> owner, PlayerRef p) {
    Loc origin = p.eyeLocation().add(p.location().direction().multiply(0.5));
    RiftCues.play(owner, origin, RiftCues.POCKET, FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter cueFx) -> {
      cueFx.particle(Particles.REVERSE_PORTAL, 3, 0, 0, 0, 0.15, 0.02)
          .chord(Sounds.PARTICLE_SOUL_ESCAPE, 1f, 0.8f, Sounds.BLOCK_ENDER_CHEST_OPEN, 1f, 1.0f, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4f, 1.4f);
      RiftCues.coilRig(owner, origin.add(0D, -0.5D, 0D), p, 0.4D, 0.8D);
    });
    String kit = owner.getSkillId().path();
    AdaptApi.platform().menus().openEnderChest(p, Text.key(TITLE).resolve(p), new WindowLook(kit + ":ender_chest", kit, ENDER_CHEST));
  }



  @ConfigDescription("Open an enderchest by left-clicking it in your hand.")
  protected static class Config extends AdaptationConfig {
    public Config() {
      baseCost = 2;
      costFactor = 1;
      maxLevel = 1;
      initialCost = 2;
    }
  }

  public enum Gesture { CURRENT, LEFT, RIGHT_AIR }
}
