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
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.concurrent.ThreadLocalRandom;

public class NetherWitherResist extends SimpleAdaptation<NetherWitherResist.Config> {
  private static final Rgb WARD_SOUL = new Rgb(90, 200, 210);
  public static final Id ID = Id.adapt("nether/wither_resist");
  private static final Id WITHER = Id.minecraft("wither");
  private final NetherWitherWard ward = new NetherWitherWard(this, this::fx, cooldowns());

  public NetherWitherResist() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_chestplate"));
    setInterval(9283);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wither_rose"))
        .key("challenge_nether_wither_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("nether_star"))
            .key("challenge_nether_wither_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_nether_wither_100", "nether.wither-resist.negated", 100, 300);
    registerMilestone("challenge_nether_wither_1k", "nether.wither-resist.negated", 1000, 1000);
  }

  @Override
  public void addStats(int level, StatLines v) {
    int chance = (int) (getConfig().basePieceChance + getConfig().getChanceAddition() * level);
    statLore(v, chance + "%", 1);
    v.addLore(TextFormat.GRAY + Text.key("adapt.nether.wither_resist.passive").resolve());
  }

  @Handle(ignoreCancelled = false)
  public void onEntityDamage(EntityDamageEvent e) {
    if (e.cause() == DamageCause.WITHER && e.entity() instanceof PlayerRef p) {
      withAdaptedPlayer(p, e, () -> {
        double chance = getTotalChange(p);
        double roll = ThreadLocalRandom.current().nextDouble(100D);
        if (winsChanceRoll(chance, roll)) {
          e.setCancelled(true);
          if (masterworked(p)) {
            p.removeEffect(WITHER);
          }
          addStat(p, "nether.wither-resist.negated", 1);
          ward.feedback(p, chance >= 100D);
        }
      });
    }
  }

  public static boolean winsChanceRoll(double chance, double roll) {
    if (!Double.isFinite(chance) || !Double.isFinite(roll) || roll < 0D || roll >= 100D) {
      return false;
    }

    double boundedChance = Math.max(0D, Math.min(100D, chance));
    return roll < boundedChance;
  }

  private double getTotalChange(PlayerRef p) {
    double perPiece = getConfig().basePieceChance + getConfig().chanceAddition * getActiveLevel(p);
    int pieces = NetherWitherWard.netheritePieces(p);
    double total = 0.0D;
    for (int piece = 0; piece < pieces; piece++) {
      total += perPiece;
    }
    return total;
  }

  static void wardFx(ContentComponent owner, FxEmitter emit, Loc center, PlayerRef cause, boolean mastery) {
    Looks.shellRig(owner, center, mastery ? 1.2D : 0.9D, false, 12, WARD_SOUL, FxKind.AESTHETIC, cause);
    emit.burst(Particles.SCULK_SOUL, 3, 0.5D)
        .burst(Particles.CRIT, 4, 0.6D)
        .chord(Sounds.PARTICLE_SOUL_ESCAPE, 0.35F, 0.8F, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.4F, 0.5F);
    if (mastery) {
      emit.column(Particles.END_ROD, 6, 1.4D).sound(Sounds.PARTICLE_SOUL_ESCAPE, 0.35F, 1.1F);
    }
  }

  @ConfigDescription("Wearing Netherite Armor has a chance to negate the wither effect.")
  public static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Base Piece Chance for the Nether Wither Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double basePieceChance = 10;
    @ConfigDoc(value = "Controls Chance Addition for the Nether Wither Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    private double chanceAddition = 5;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }

    public void setBasePieceChance(double basePieceChance) {
      this.basePieceChance = basePieceChance;
    }

    public double getChanceAddition() {
      return chanceAddition;
    }

    public void setChanceAddition(double chanceAddition) {
      this.chanceAddition = chanceAddition;
    }
  }
}
