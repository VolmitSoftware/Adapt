package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Excavation, third ability: every parry on natural ground hurls a clod of the ground under you into
 * the attacker's face. It hurts, blinds, slows and shoves the attacker back.
 */
public final class Mudslide extends ShieldAbility<Mudslide.Config> {
  private static final Id MUD_BREAK = Id.minecraft("block.mud.break");

  public Mudslide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("clay_ball"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.f(byLevel(c.damageByLevel, level), 0), 1);
    statLore(v, Format.duration(c.blindTicks * 50D, 0), 2);
    statLore(v, Format.duration(c.slowTicks * 50D, 0), 3);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && ground(defender) != null) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef p = use.player();
    BlockRef ground = ground(p);
    if (attacker == null || ground == null || !attacker.isValid() || !canDamageTarget(p, attacker)) {
      return Outcome.MISSED;
    }
    Id block = ground.type();
    int level = use.level();
    if (GuardFx.lob(p, ground.state(), p.location().add(0, 0.3D, 0), attacker, (EntityRef struck) -> land(p, attacker, block, level))) {
      return Outcome.QUIET;
    }
    AdaptApi.scheduler().runEntity(attacker, () -> land(p, attacker, block, level));
    return Outcome.QUIET;
  }

  private void land(PlayerRef p, LivingRef attacker, Id block, int level) {
    if (!attacker.isValid() || attacker.isDead()) {
      return;
    }
    Config c = getConfig();
    boolean player = attacker instanceof PlayerRef;
    AbilityDamage.deal(attacker, byLevel(c.damageByLevel, level), p);
    EarthShove.effect(attacker, EarthShove.BLINDNESS, player ? c.playerBlindTicks : c.blindTicks, 0);
    if (!player) {
      EarthShove.effect(attacker, EarthShove.SLOWNESS, c.slowTicks, c.slowAmplifier);
    }
    Vec3 away = attacker.location().position().subtract(p.location().position());
    EarthShove.shove(attacker, away, c.pushBlocks * c.pushSpeedPerBlock, c.pushLift);
    GuardFx.cue(this, attacker, BlockingDeclarations.CUE_MUDSLIDE, FxArgs.builder().vector("direction", away.withY(0D))
            .id("block", block).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .particle(GuardFx.crack(block), 10, 0D, 1.2D, 0D, 0.3D, 0.06D).sound(MUD_BREAK, 0.9F, 0.9F));
  }

  /** The solid natural block under the player's feet, or null on air, fluid or a block a player placed. */
  private static @Nullable BlockRef ground(PlayerRef p) {
    BlockRef below = p.world().blockAt(p.location()).relative(BlockFace.DOWN);
    return below.isSolid() && !XpProvenance.isPlayerPlaced(below) ? below : null;
  }

  @ConfigDescription("Every parry on natural ground flings a clod of it at the attacker: damage, blindness, a slog and a shove.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Clod damage at levels 1, 2 and 3.", impact = "Higher values make the clod hurt more.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks of Blindness on a creature.", impact = "Higher values blind longer.")
    int blindTicks = 20;
    @ConfigDoc(value = "Ticks of Blindness on a player.", impact = "Higher values blind players longer.")
    int playerBlindTicks = 10;
    @ConfigDoc(value = "Ticks of Slowness on a creature; players are not slowed.", impact = "Higher values hold creatures back longer.")
    int slowTicks = 40;
    @ConfigDoc(value = "Slowness amplifier on a creature; 1 is Slowness II.", impact = "Higher values slow creatures more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Blocks the attacker is pushed back.", impact = "Higher values shove farther.")
    double pushBlocks = 2D;
    @ConfigDoc(value = "Shove speed per block of push.", impact = "Higher values shove harder.")
    double pushSpeedPerBlock = 0.3D;
    @ConfigDoc(value = "Upward push of the shove.", impact = "Higher values tip the attacker off its feet.")
    double pushLift = 0.15D;
  }
}
