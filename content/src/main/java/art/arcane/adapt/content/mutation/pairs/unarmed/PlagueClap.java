package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import java.util.List;

/**
 * Unarmed leading Tragoul, third ability: a Shockwave Clap spreads Poison and Wither across its cone, or seeds a short
 * Poison I (Wither I on the undead) when nothing in the cone carries either.
 */
public final class PlagueClap extends ClapAbility<PlagueClap.Config> {
  private static final Rgb DROPLET = new Rgb(138, 30, 30);
  private static final Rgb POOL = new Rgb(90, 16, 16);
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WITHER = Id.minecraft("wither");
  private static final List<Id> PLAGUES = List.of(POISON, WITHER);

  public PlagueClap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().seedTicksByLevel, level) * 50D, 0), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<LivingRef> cone = inCone(player);
    double share = byLevel(getConfig().shareByLevel, use.level());
    boolean spread = false;
    int marked = 0;
    for (Id plague : PLAGUES) {
      EffectInstance strongest = null;
      for (LivingRef living : cone) {
        EffectInstance effect = living.effect(plague);
        if (effect != null && (strongest == null || effect.durationTicks() > strongest.durationTicks())) {
          strongest = effect;
        }
      }
      if (strongest == null) {
        continue;
      }
      int ticks = (int) Math.round(strongest.durationTicks() * share);
      LivingRef source = null;
      for (LivingRef living : cone) {
        EffectInstance carried = living.effect(plague);
        if (carried != null && carried.durationTicks() == strongest.durationTicks()) {
          source = living;
        }
      }
      boolean first = true;
      for (LivingRef living : cone) {
        EffectInstance own = living.effect(plague);
        if (ticks > 0 && (own == null || own.durationTicks() < ticks)) {
          living.addEffect(EffectInstance.of(plague, ticks, strongest.amplifier()));
          if (source != null && source != living) {
            Fx.cue(this, source.location(), new FxCue(UnarmedDeclarations.cue("plague_spread"), FxArgs.builder()
                    .vector("to", living.location().position()).flag("first", first).build()), FxPriority.COMBAT,
                FxKind.AESTHETIC, player, (FxEmitter fx) -> {
                });
            first = false;
          }
          seed(player, living, plague.equals(WITHER), ticks, marked++);
          spread = true;
        }
      }
    }
    if (!spread && !cone.isEmpty()) {
      int ticks = byLevel(getConfig().seedTicksByLevel, use.level());
      for (LivingRef living : cone) {
        boolean wither = living.has(EntityTrait.UNDEAD);
        living.addEffect(EffectInstance.of(wither ? WITHER : POISON, ticks, 0));
        seed(player, living, wither, ticks, marked++);
      }
      spread = true;
    }
    if (!spread) {
      return Outcome.MISSED;
    }
    release(player, 0D);
    Fx.now(this, player.location().add(player.location().direction()), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_HONEY_BLOCK_SLIDE, 0.5F, 0.6F);
    return Outcome.INSTANT;
  }

  /**
   * The blood thrown off {@code living} where the clap reached it, its pool, and the drip it carries while the plague
   * lasts. Plain viewers get dust at the same points; the lasting drip is left to the vanilla hurt flashes.
   */
  private void seed(PlayerRef player, LivingRef living, boolean wither, int ticks, int index) {
    Loc contact = FxAnchors.contact(living, player.location());
    Vec3 away = living.location().position().subtract(player.location().position());
    double feet = living.location().y() - contact.y() + 0.05D;
    Fx.cue(this, contact, new FxCue(UnarmedDeclarations.cue("plague_seed"), FxArgs.builder().integer("index", index)
            .flag("wither", wither).vector("direction", away).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.dust(DROPLET, 1.0F), 4, 0D, 0D, 0D, 0.15D, 0.05D)
            .particle(Particles.dust(POOL, 1.3F), 3, 0D, feet, 0D, 0.25D, 0D));
    FxAttach carrier = Fx.attachForClients(this, living, new FxCue(UnarmedDeclarations.cue("plague_carrier"),
        FxArgs.builder().integer("ticks", ticks).number("height", living.height()).build()), FxKind.AESTHETIC, player);
    if (carrier.active()) {
      AdaptApi.scheduler().runEntity(living, carrier::end, ticks, carrier::end);
    }
    PackScene pool = PackScene.open(this, living.location(), 48D, 10, FxKind.AESTHETIC, player, 1D);
    if (pool != null) {
      pool.part(PackLook.BLOOD, null, Vec3.ZERO, new Vec3(0.4D, 0.4D, 0.4D), Quat.IDENTITY, 0D);
      pool.show();
      pool.later(6, () -> pool.end(4, 1D));
    }
  }

  @ConfigDescription("A Shockwave Clap spreads the Poison and Wither in its cone to the rest of it, or infects a clean cone: Wither for the undead, Poison for the rest.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Share of the remaining Poison or Wither time spread at levels 1, 2 and 3.", impact = "Higher values spread longer plagues.")
    double[] shareByLevel = {0.75D, 0.9D, 1D};
    @ConfigDoc(value = "Ticks of Poison I, or Wither I on the undead, a clean cone gets at levels 1, 2 and 3.", impact = "Higher values keep the plague on longer.")
    int[] seedTicksByLevel = {60, 80, 100};

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8000L};
    }
  }
}
