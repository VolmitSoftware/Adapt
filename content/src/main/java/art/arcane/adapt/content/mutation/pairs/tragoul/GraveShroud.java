package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * TragOul leading Stealth, third ability: a corpse your Corpse Explosion bursts leaves a smoke cloud. Standing in it
 * hides you and shakes off the mobs hunting you, as a Smoke Pellet cloud does.
 */
public final class GraveShroud extends PairAbility<GraveShroud.Config> {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final Rgb GRAVE_GREY = new Rgb(96, 98, 92);
  private static final int PULSE_TICKS = 10;

  public GraveShroud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
    requires(TragoulCorpseExplosion.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().cloudTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer != null && getActiveLevel(killer) > 0 && NovaBursts.explosionLevel(killer) > 0
        && !GolemKillCredit.isGolemKill(e.entity()) && !NovaBursts.suppressed(e.entity())) {
      fire(killer, e.entity(), e.entity().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc cloud = use.at();
    if (cloud == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ticks = byLevel(getConfig().cloudTicksByLevel, use.level());
    if (openField(player, cloud, ticks)) {
      return Outcome.lasting(player, ticks);
    }
    int pulses = Math.max(1, (ticks + PULSE_TICKS - 1) / PULSE_TICKS);
    for (int pulse = 0; pulse < pulses; pulse++) {
      AdaptApi.scheduler().runAt(cloud, () -> pulse(player, cloud), (long) pulse * PULSE_TICKS);
    }
    fx(cloud.add(0, 0.5D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.6F, 0.6F);
    return Outcome.lasting(player, ticks);
  }

  /**
   * The cloud as Stealth's smoke field in grave grey: it blocks sight for real, and the owner stepping into it is
   * hidden and shakes off the mobs hunting them. False where fields do not exist.
   */
  private boolean openField(PlayerRef player, Loc cloud, int ticks) {
    FieldSpec.Builder spec = FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, getConfig().radius)
        .shape(FieldSpec.Shape.SPHERE, getConfig().radius)
        .lifetimeTicks(ticks)
        .owner(player)
        .blocksSight()
        .onEnter((Field field, EntityRef entity) -> {
          if (entity.uuid().equals(player.uuid())) {
            AdaptApi.scheduler().runEntity(player, () -> {
              player.addEffect(EffectInstance.of(INVISIBILITY, ticks, 0).withAmbient(true).withParticles(false));
              StealthSmoke.shakeOff(player, getConfig().shakeRadius);
            });
          }
        })
        .onLeave((Field field, EntityRef entity) -> {
          if (entity.uuid().equals(player.uuid())) {
            AdaptApi.scheduler().runEntity(player, () -> player.removeEffect(INVISIBILITY));
          }
        });
    if (StealthFx.openSmoke(this, cloud, spec, getConfig().radius, ticks, StealthFx.smokeTint(GRAVE_GREY), player)
        .isEmpty()) {
      return false;
    }
    fx(cloud.add(0, 0.5D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.6F, 0.6F);
    return true;
  }

  private void pulse(PlayerRef player, Loc cloud) {
    double radius = getConfig().radius;
    fx(cloud.add(0, 0.6D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.CAMPFIRE_COSY_SMOKE, 8, radius * 0.5D, 0.4D, radius * 0.5D, 0.02D, 0.01D);
    if (!player.isOnline() || player.isDead() || !player.location().sameWorld(cloud)
        || player.location().distanceSquared(cloud) > radius * radius) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      player.addEffect(EffectInstance.of(INVISIBILITY, PULSE_TICKS + 5, 0).withAmbient(true).withParticles(false));
      StealthSmoke.shakeOff(player, getConfig().shakeRadius);
    });
  }

  @ConfigDescription("Corpse Explosion leaves a smoke cloud that hides you while you stand in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the smoke cloud lasts at levels 1, 2 and 3.", impact = "Higher values keep the cloud up longer.")
    int[] cloudTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Blocks from the corpse that count as inside the cloud.", impact = "Higher values make the cloud easier to stand in.")
    double radius = 2.5D;
    @ConfigDoc(value = "Blocks around you in which hunting mobs lose you while you stand in the cloud.", impact = "Higher values shake off mobs from further away.")
    double shakeRadius = 16D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
