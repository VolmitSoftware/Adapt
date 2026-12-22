package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PathSweep;
import art.arcane.adapt.content.mutation.pairs.WeaponStrike;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Agility, first ability: an Air Dash with a sword in hand cuts every creature in its lane with a full
 * sword hit, and the first dash of an airtime that cuts gives one dash back.
 */
public final class PassingCut extends PairAbility<PassingCut.Config> {
  private static final Id REFUND = Id.adapt("swords/passing_cut_refund");

  private final Map<UUID, Subscription> sweeps = playerState();

  public PassingCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    AgilityDash.onDash(getId(), this::dashed);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageMultiplierByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().maxTargetsByLevel, level), 2);
    statLore(v, getConfig().refundsPerAirtime, 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    if (isRuntimeRegistered() && getActiveLevel(player) > 0 && SwordsKit.isSword(player.inventory().mainHand())) {
      fire(player, null, player.location(), false, start);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    AgilityDash.DashStart start = context(AgilityDash.DashStart.class);
    PlayerRef player = use.player();
    ItemRef sword = player.inventory().mainHand();
    if (start == null || !SwordsKit.isSword(sword)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    ItemRef held = sword.copy();
    Vec3 direction = heading(start.direction(), player);
    double share = byLevel(getConfig().damageMultiplierByLevel, level);
    int[] cuts = {0};
    Subscription previous = sweeps.remove(player.uuid());
    if (previous != null) {
      previous.cancel();
    }
    sweeps.put(player.uuid(), PathSweep.track(player, getConfig().laneWidth / 2D, getConfig().sweepTicks,
        byLevel(getConfig().maxTargetsByLevel, level),
        (PlayerRef mover, LivingRef target) -> cut(mover, target, held, share, direction, cuts)));
    dashFx(player, direction);
    return Outcome.QUIET;
  }

  private boolean cut(PlayerRef player, LivingRef target, ItemRef sword, double share, Vec3 direction, int[] cuts) {
    if (shielded(player, target) || isProtectedFriendly(player, target)) {
      return false;
    }
    double before = target.health();
    if (!WeaponStrike.strike(this, player, target, sword, share, share, direction.multiply(getConfig().pushSpeed))) {
      return false;
    }
    SwordsKit.applyOnHit(player, target, sword, Math.max(0D, before - target.health()), false);
    TempestFlow flow = SwordsKit.tempestFlow(player);
    if (flow != null) {
      flow.add(player);
    }
    refund(player);
    hitFx(player, target, direction, cuts[0]++);
    return true;
  }

  /** One dash back for the first cutting dash of an airtime, only while a charge was spent. */
  private void refund(PlayerRef player) {
    int most = getConfig().refundsPerAirtime;
    if (AgilityMoves.Airtime.count(player, REFUND) < most && AgilityMoves.refundAirCharges(player, 1)) {
      AgilityMoves.Airtime.take(player, REFUND, most);
    }
  }

  /** A raised shield facing the dasher blocks the cut, as it blocks a swing. */
  static boolean shielded(PlayerRef player, LivingRef target) {
    if (!(target instanceof PlayerRef blocker) || !blocker.isBlocking()) {
      return false;
    }
    Vec3 toward = player.location().position().subtract(blocker.location().position()).withY(0D);
    Vec3 facing = blocker.location().direction().withY(0D);
    return toward.lengthSquared() < 1.0E-6D || facing.dot(toward) > 0D;
  }

  private void dashFx(PlayerRef player, Vec3 direction) {
    Loc feet = player.location();
    cue(feet, new FxCue(SwordsDeclarations.CUE_PASSING_CUT, FxArgs.builder().vector("direction", direction).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .trail(Particles.dust(SkillMaterial.AGILITY_AIR, 0.7F), direction.x(), 0D, direction.z(), getConfig().streakLength, 6)
            .sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.3F, 1.3F));
    SwordsPack.card(this, feet.add(0D, 0.9D, 0D), player, PackLook.STREAK, SkillMaterial.AGILITY_AIR, 1.2D, 6);
  }

  private void hitFx(PlayerRef player, LivingRef target, Vec3 direction, int index) {
    Loc contact = FxAnchors.contact(target, player.location());
    boolean voiced = index < Signature.ACCENT_CAP;
    float pitch = (float) (getConfig().cutPitch + getConfig().cutPitchStep * Math.min(index, Signature.ACCENT_CAP));
    cue(contact, new FxCue(SwordsDeclarations.CUE_PASSING_CUT, FxArgs.builder().vector("direction", direction)
            .flag("cut", true).flag("voice", voiced).number("pitch", pitch).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          fx.particle(Particles.CRIT, 4, 0D, 0D, 0D, 0.12D, 0.2D)
              .particle(Particles.dust(SkillMaterial.SWORDS_STEEL, 0.6F), 3, 0D, 0D, 0D, 0.1D, 0D);
          if (voiced) {
            fx.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.6F, pitch);
          }
        });
    SwordsPack.card(this, contact, player, PackLook.IMPACT, SkillMaterial.SWORDS_STEEL, 0.4D, 4);
  }

  private static Vec3 heading(Vec3 thrown, PlayerRef player) {
    Vec3 flat = thrown.withY(0D);
    if (flat.lengthSquared() < 1.0E-6D) {
      flat = player.location().direction().withY(0D);
    }
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  @Override
  public void unregister() {
    for (Subscription sweep : sweeps.values()) {
      sweep.cancel();
    }
    sweeps.clear();
    super.unregister();
  }

  @ConfigDescription("An Air Dash with a sword cuts every creature in its lane with a full sword hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a full sword hit each creature in the lane takes at levels 1, 2 and 3.", impact = "Higher values cut harder.")
    double[] damageMultiplierByLevel = {0.8D, 1D, 1.2D};
    @ConfigDoc(value = "Most creatures one dash cuts at levels 1, 2 and 3.", impact = "Higher values cut through bigger packs.")
    int[] maxTargetsByLevel = {3, 4, 6};
    @ConfigDoc(value = "Width of the lane the dash cuts, in blocks.", impact = "Higher values cut creatures farther from the dash line.")
    double laneWidth = 1.6D;
    @ConfigDoc(value = "Ticks after the dash starts that the lane keeps cutting.", impact = "Higher values cut along a longer stretch.")
    int sweepTicks = 8;
    @ConfigDoc(value = "Dashes given back per airtime by a dash that cuts.", impact = "Higher values allow longer dash chains in the air.")
    int refundsPerAirtime = 1;
    @ConfigDoc(value = "Speed each cut creature is pushed along the dash, in blocks per tick.", impact = "Higher values throw creatures farther.")
    double pushSpeed = 0.2D;
    @ConfigDoc(value = "Length of the plain wind streak along the dash, in blocks.", impact = "Visual only.")
    double streakLength = 3D;
    @ConfigDoc(value = "Pitch of the first cut's sweep sound.", impact = "Sound only.")
    double cutPitch = 1.3D;
    @ConfigDoc(value = "Pitch added for each further cut of one dash.", impact = "Sound only.")
    double cutPitchStep = 0.1D;
  }
}
