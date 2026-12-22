package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Discovery leading Brewing, second ability: when Experimental Resistance saves you, your strongest Healing,
 * Regeneration or Absorption potion is drunk one level stronger and the save takes no levels. At the top level the
 * healing also reaches allies beside you.
 */
public final class PotionPawn extends ResistPayingAbility<PotionPawn.Config> {
  private static final Id HEALING = Brews.INSTANT_HEALTH;
  private static final Id REGENERATION = Brews.REGENERATION;
  private static final Id ABSORPTION = Id.minecraft("absorption");
  private static final Set<Id> HEALS = Set.of(HEALING, REGENERATION, ABSORPTION);

  public PotionPawn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + getConfig().amplifierBonus, 1);
    statLore(v, onOff(level >= getConfig().splashLevel), 2);
  }

  @Override
  protected boolean covers(PlayerRef player, int level, int levels) {
    return best(player) != null;
  }

  @Override
  protected boolean pay(PlayerRef player, int level, int levels) {
    CarriedPotions.Pick pick = best(player);
    if (pick == null) {
      return false;
    }
    List<EffectInstance> stronger = new ArrayList<>(pick.effects().size());
    for (EffectInstance effect : pick.effects()) {
      stronger.add(EffectInstance.of(effect.type(), effect.durationTicks(),
          Math.min(getConfig().maxAmplifier, effect.amplifier() + getConfig().amplifierBonus))
          .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
    }
    Rgb tint = tint(stronger);
    CarriedPotions.drink(player, pick, stronger);
    boolean splash = level >= getConfig().splashLevel;
    if (splash) {
      shareWithAllies(player, stronger);
    }
    cue(player, new FxCue(Id.adapt("discovery/potion_pawn"), FxArgs.builder().color("tint", tint).flag("splash", splash)
        .number("radius", getConfig().allyRadius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
          Vec3 hand = FxAnchors.handOffset(player, Hand.MAIN_HAND);
          Vec3 forward = Vec3.fromRotation(player.location().yaw(), 0F);
          ParticleSpec drops = Particles.dust(tint, 1.0F);
          emitter.particle(drops, 3, hand.x(), hand.y() + 0.15D, hand.z(), 0.05D, 0D);
          emitter.particle(drops, 3, 0D, 0.05D, 0D, 0.2D, 0D);
          if (splash) {
            emitter.dustRing(tint, getConfig().allyRadius, 20, 1.0F);
          }
          DiscoveryRigs.tip(this, player.location(), PairFinds.item("glass_bottle", 1), hand, 0.35D, Quat.IDENTITY,
              Quat.axisAngle((float) forward.x(), 0F, (float) forward.z(), (float) (Math.PI / 2D)), 6, 10, player);
        });
    return true;
  }

  private void shareWithAllies(PlayerRef player, List<EffectInstance> effects) {
    double radius = getConfig().allyRadius;
    for (EntityRef near : player.world().nearbyEntities(player.location().position(), radius, radius, radius)) {
      if (near instanceof LivingRef ally && !ally.uuid().equals(player.uuid()) && ally.isValid() && !ally.isDead()
          && TargetRules.isAlly(player, ally)
          && ally.location().distanceSquared(player.location()) <= radius * radius) {
        Brews.apply(ally, effects, null);
      }
    }
  }

  /** The colour of the drunk potion's strongest effect: healing red, regeneration pink, absorption gold. */
  static Rgb tint(List<EffectInstance> effects) {
    if (Brews.carries(effects, Set.of(HEALING))) {
      return new Rgb(0xF8, 0x24, 0x23);
    }
    return Brews.carries(effects, Set.of(ABSORPTION)) ? new Rgb(0xE5, 0xC2, 0x3B) : new Rgb(0xCD, 0x5C, 0xAB);
  }

  /** The strongest carried healing potion: no harmful effect, ranked by level then length. */
  static CarriedPotions.Pick best(PlayerRef player) {
    return CarriedPotions.best(player, (List<EffectInstance> effects) -> Brews.carries(effects, HEALS) && !Brews.anyHarmful(effects),
        (List<EffectInstance> effects) -> CarriedPotions.amplifier(effects, HEALS) * 1_000_000D
            + CarriedPotions.duration(effects, HEALS));
  }

  @ConfigDescription("Experimental Resistance drinks your strongest healing potion one level stronger and takes no levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Levels added to the potion's strength when it is drunk for a save.", impact = "Higher values drink stronger potions.")
    int amplifierBonus = 1;
    @ConfigDoc(value = "Highest strength a drunk potion reaches; 2 is level III.", impact = "Higher values let stronger potions through.")
    int maxAmplifier = 2;
    @ConfigDoc(value = "The ability level from which allies beside you get the healing too.", impact = "Lower values share the healing sooner.")
    int splashLevel = 3;
    @ConfigDoc(value = "Blocks around you in which allies share the healing.", impact = "Higher values reach farther allies.")
    double allyRadius = 4D;
  }
}
