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

package art.arcane.adapt.content.adaptation.sword.effects;

import art.arcane.adapt.content.adaptation.PeriodicDamage;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.concurrent.ThreadLocalRandom;

/**
 * EffectLib-style bleed: every {@code periodTicks} for {@code iterations} runs, the block break effect of
 * {@code material} plays at the target's eye block or the block below it. The damaging form also deals magic
 * damage, credited to the caster, on every run.
 */
public final class DamagingBleedEffect {
  private static final Id MAGIC = Id.minecraft("magic");
  private final double damage;
  private final LivingRef target;
  private final PlayerRef source;

  public DamagingBleedEffect(DamageContext context) {
    this.damage = context.damage();
    this.target = context.target();
    this.source = context.source();
  }

  public void start(ContentComponent owner, Id material, int iterations, int periodTicks) {
    bleed(owner, source, target, material, iterations, periodTicks, () -> AdaptApi.scheduler().runEntity(target, this::applyDamage));
  }

  void applyDamage() {
    PeriodicDamage.pulse(target, () -> target.damage(damage, MAGIC, source));
  }

  /** Bleed visual without damage. */
  public static void startVisual(ContentComponent owner, PlayerRef cause, EntityRef target, Id material, int iterations,
                                 int periodTicks) {
    bleed(owner, cause, target, material, iterations, periodTicks, null);
  }

  private static void bleed(ContentComponent owner, PlayerRef cause, EntityRef target, Id material, int iterations,
                            int periodTicks, Runnable pulse) {
    if (iterations < 1) {
      return;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(material);
    schedule(owner, cause, target, state, Math.max(1, periodTicks), iterations, pulse, 1);
  }

  private static void schedule(ContentComponent owner, PlayerRef cause, EntityRef target, BlockStateRef state,
                               int periodTicks, int remaining, Runnable pulse, int delayTicks) {
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead()) {
        return;
      }
      run(owner, cause, target, state, pulse);
      if (remaining > 1) {
        schedule(owner, cause, target, state, periodTicks, remaining - 1, pulse, periodTicks);
      }
    }, delayTicks);
  }

  private static void run(ContentComponent owner, PlayerRef cause, EntityRef target, BlockStateRef state, Runnable pulse) {
    Id stain = stain(state);
    Loc drop = stain == null ? null : GearRigs.floor(target.location());
    if (drop != null) {
      double spread = ThreadLocalRandom.current().nextDouble() * Math.PI * 2D;
      GearRigs.splat(owner, drop.add(Math.cos(spread) * 0.3D, 0D, Math.sin(spread) * 0.3D), stain, 0.22D, 26, FxKind.AESTHETIC, cause,
          GearRigs.EVERYONE);
    }
    if (pulse != null) {
      pulse.run();
    }
  }

  /** The stain a bleed of {@code state} leaves: green goo for plant matter, blood otherwise; null for none. */
  private static @Nullable Id stain(@Nullable BlockStateRef state) {
    if (state == null || state.isAir()) {
      return null;
    }
    String path = state.type().path();
    return path.contains("fern") || path.contains("grass") || path.contains("leaves") ? Id.minecraft("slime_block") : Id.minecraft("red_concrete");
  }

  public record DamageContext(double damage, LivingRef target, PlayerRef source) {
  }
}
