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
package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.concurrent.ThreadLocalRandom;

public class NetherFireResist extends SimpleAdaptation<NetherFireResist.Config> {
  public static final Id ID = Id.adapt("nether/fire_resist");
  private static final Rgb ORANGE = Rgb.of(0xFFA500);
  private final NetherFireFizzle fizzle = new NetherFireFizzle(this, cooldowns());

  public NetherFireResist() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("fire_charge"));
    setInterval(4333);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("fire_charge"))
        .key("challenge_nether_fire_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("magma_cream"))
            .key("challenge_nether_fire_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_nether_fire_200", "nether.fire-resist.negated", 200, 300);
    registerMilestone("challenge_nether_fire_5k", "nether.fire-resist.negated", 5000, 1000);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.RED, "+ ", Format.pc(getFireResist(level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(EntityDamageEvent e) {

    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    withAdaptedPlayer(p, e, () -> {
      double chance;
      if (NetherFireFizzle.isBurn(e.cause())) {
        chance = getFireResist(getActiveLevel(p));
      } else if (e.cause() == DamageCause.LAVA && masterworked(p)) {
        chance = getFireResist(getActiveLevel(p)) * getConfig().masterworkLavaChanceFactor;
      } else {
        return;
      }

      if (ThreadLocalRandom.current().nextDouble() < chance) {
        e.setCancelled(true);
        addStat(p, "nether.fire-resist.negated", 1);
        fizzle.play(p);
      }
    });
  }

  public double getFireResist(double level) {
    return Math.min(1D, getConfig().fireResistBase + (getConfig().fireResistFactor * Math.min(level, getMaxLevel())));
  }


  static void fizzleFx(Adaptation<?> owner, PlayerRef p, boolean warded) {
    FxEmitter emit = Fx.now(owner, p.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p)
        .particle(Particles.SMOKE, 5, 0D, 0.2D, 0D, 0.3D, 0.02D)
        .particle(Particles.SPLASH, 3, 0D, 0.1D, 0D, 0.3D, 0.0D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.3F, 1.5F);
    if (warded) {
      Looks.wave(owner, p.location(), 0.3D, 0.9D, 10, ORANGE, FxKind.FUNCTIONAL, p);
      emit.sound(Sounds.BLOCK_FIRE_AMBIENT, 0.25F, 0.9F);

    }
  }

  @ConfigDescription("Chance to negate the burning effect.")
  public static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Fire Resist Base for the Nether Fire Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double fireResistBase = 0.10;
    @ConfigDoc(value = "Controls Fire Resist Factor for the Nether Fire Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double fireResistFactor = 0.25;
    @ConfigDoc(value = "Share of the burn negate chance that also negates lava contact damage while Nether is masterworked.", impact = "Higher values make lava damage easier to shrug off.")
    double masterworkLavaChanceFactor = 0.5;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 3;
      initialCost = 2;
    }
  }
}
