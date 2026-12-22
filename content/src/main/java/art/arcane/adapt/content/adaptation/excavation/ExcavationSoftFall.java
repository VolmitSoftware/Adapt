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

package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class ExcavationSoftFall extends SimpleAdaptation<ExcavationSoftFall.Config> {
  public static final Id ID = Id.adapt("excavation/soft_fall");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  /** Fixed order: Buried Alive's block journal saves indexes into it, so only append. */
  private static final List<String> SOFT_GROUND = List.of("dirt", "grass_block", "coarse_dirt", "rooted_dirt", "podzol",
      "mycelium", "dirt_path", "farmland", "sand", "red_sand", "gravel", "clay", "mud", "muddy_mangrove_roots",
      "soul_sand", "soul_soil", "snow", "snow_block");

  public ExcavationSoftFall() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("sand"));
    setInterval(3530);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("sand"))
        .key("challenge_excavation_softfall_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_excavation_softfall_1k", "excavation.soft-fall.damage-prevented", 1000, 500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getReduction(level), 0), 1);
    v.addLore(TextFormat.GRAY + Text.key("adapt.excavation.soft_fall.lore2").resolve());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef p)) {
      return;
    }

    BlockRef feet = p.world().blockAt(p.location());
    if (!isSoftGround(feet.type()) && !isSoftGround(feet.relative(BlockFace.DOWN).type())) {
      return;
    }

    withAdaptedPlayer(p, e, () -> {
      int level = getActiveLevel(p);
      if (level <= 0) {
        return;
      }

      double reduction = getReduction(level);
      double prevented = e.damage() * reduction;
      if (prevented <= 0) {
        return;
      }

      e.setDamage(Math.max(0, e.damage() - prevented));
      boolean fullNegate = false;
      if (e.damage() <= 0.01) {
        e.setCancelled(true);
        fullNegate = true;
      }

      BlockRef soft = isSoftGround(feet.type()) ? feet : feet.relative(BlockFace.DOWN);
      BlockStateRef groundData = soft.state();
      Loc at = p.location();
      float pitch = (float) Math.max(0.5D, 0.9D - (prevented * 0.02D));
      if (!cushion(this, at, soft.type(), fullNegate, prevented, "soft_cushion", p)) {
        cushionPuff(fx(at, FxPriority.TRANSITION, FxKind.AESTHETIC, p), groundData, prevented)
            .chord(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.6f, pitch, Sounds.BLOCK_SAND_BREAK, 0.4f, 0.8f);

        if (fullNegate) {
          cushionRing(this, at, p);
        }
      }

      addStat(p, "excavation.soft-fall.damage-prevented", prevented);
      xp(p, prevented * getConfig().xpPerDamagePrevented);
      if (prevented >= getConfig().masterworkHeaveMinPrevented && masterworked(p)) {
        heave(p, at, prevented);
      }
    });
  }

  /** The masterwork landing: hostile mobs around a cushioned landing are thrown back and slowed. */
  private void heave(PlayerRef p, Loc at, double prevented) {
    double radius = getConfig().masterworkHeaveRadius;
    double damage = prevented * getConfig().masterworkHeaveDamageShare;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef target) || entity instanceof PlayerRef
          || !ExcavationEarthMover.isEarthMoverTarget(entity) || !canDamageTarget(p, target)) {
        continue;
      }
      Vec3 away = target.location().position().subtract(at.position()).withY(0D);
      Vec3 push = (away.lengthSquared() < 0.01D ? new Vec3(1D, 0D, 0D) : away.normalize())
          .multiply(getConfig().masterworkHeaveForce).withY(getConfig().masterworkHeaveLift);
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && !target.isDead() && p.isOnline()) {
          ExcavationHeave.heave(p, target, damage, push, SLOWNESS, getConfig().masterworkHeaveSlowTicks, 0);
        }
      });
    }
  }

  /**
   * The modded landing: a mound of the {@code ground} block heaves round the feet, larger the more damage was
   * {@code prevented}, with the ground's own landing sound ({@code cue} picks it); a full negation lands with a muffled
   * thud. Plain viewers get the dust and crumb puff. False, with nothing played, where ground shocks are not drawn.
   */
  public static boolean cushion(ContentComponent owner, Loc at, Id ground, boolean full, double prevented, String cue,
                                @Nullable PlayerRef cause) {
    if (!ExcavationFidelity.shocks()) {
      return false;
    }
    FxArgs.Builder args = FxArgs.builder().id("block", ground).number("prevented", prevented);
    if (full) {
      args.id("thud", Sounds.BLOCK_WOOL_FALL);
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(ground);
    ExcavationFidelity.cue(owner, at, cue, args.build(), FxPriority.TRANSITION, FxKind.AESTHETIC, cause,
        (FxEmitter fx) -> cushionPuff(fx, state, prevented));
    return true;
  }

  /** The dust cloud and the crumbs of the landed block a cushioned landing kicks up, more the more it took. */
  static FxEmitter cushionPuff(FxEmitter fx, @Nullable BlockStateRef ground, double prevented) {
    fx.particle(Particles.CLOUD, (int) Math.min(20.0D, 4.0D + prevented), 0, 0.1D, 0, 0.3D, 0.02D);
    if (ground != null) {
      fx.particle(Particles.blockCrack(ground), Math.min(12, 3 + (int) prevented), 0, 0.1D, 0, 0.3D, 0.05D);
    }
    return fx;
  }

  /** The ring of dust and the soft thud of a fully cushioned landing. */
  public static void cushionRing(Adaptation<?> owner, Loc center, PlayerRef cause) {
    TradeLooks.heave(owner, center, 0.3D, 1.5D, 0.12D, TradeLooks.ground(center), 10, FxKind.AESTHETIC, cause);
    FxTimeline.at(owner, center, FxKind.AESTHETIC, cause)
        .duration(1)
        .priority(FxPriority.TRANSITION)
        .cullRadius(20)
        .frame((fx, tick, progress) -> fx.sound(Sounds.BLOCK_WOOL_FALL, 0.5f, 1.2f))
        .start();
  }

  /** Soft ground type paths, in their fixed order. */
  public static List<String> softGround() {
    return SOFT_GROUND;
  }

  /** Whether {@code type} is soft diggable ground that cushions a landing. */
  public static boolean isSoftGround(Id type) {
    return type.isMinecraft() && SOFT_GROUND.contains(type.path());
  }

  public double getReduction(int level) {
    return Math.min(getConfig().maxReduction, getConfig().reductionBase + (getLevelPercent(level) * getConfig().reductionFactor));
  }


  @ConfigDescription("Landing on soft diggable ground reduces fall damage, up to full negation.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Reduction Base for the Excavation Soft Fall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double reductionBase = 0.15;
    @ConfigDoc(value = "Controls Reduction Factor for the Excavation Soft Fall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double reductionFactor = 0.85;
    @ConfigDoc(value = "Controls Max Reduction for the Excavation Soft Fall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxReduction = 1.0;
    @ConfigDoc(value = "Controls Xp Per Damage Prevented for the Excavation Soft Fall adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerDamagePrevented = 3.0;
    @ConfigDoc(value = "Fall damage a masterworked landing must cushion before it heaves nearby hostile mobs.", impact = "Higher values need a longer fall before the heave.")
    double masterworkHeaveMinPrevented = 4.0;
    @ConfigDoc(value = "Radius in blocks of the masterworked landing heave.", impact = "Higher values reach mobs farther from the landing.")
    double masterworkHeaveRadius = 4.0;
    @ConfigDoc(value = "Share of the cushioned fall damage the heave deals to each hostile mob.", impact = "Higher values make long falls hit harder.")
    double masterworkHeaveDamageShare = 0.5;
    @ConfigDoc(value = "Horizontal push of the masterworked landing heave.", impact = "Higher values knock mobs farther back.")
    double masterworkHeaveForce = 0.9;
    @ConfigDoc(value = "Upward lift of the masterworked landing heave.", impact = "Higher values toss mobs higher.")
    double masterworkHeaveLift = 0.35;
    @ConfigDoc(value = "Ticks of Slowness the masterworked landing heave leaves on mobs it hits.", impact = "Higher values keep heaved mobs slow longer.")
    int masterworkHeaveSlowTicks = 60;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
