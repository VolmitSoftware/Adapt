package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Blocking, third ability: every hit your shield blocks stores a blow, and your next sword hit spends
 * all of them as extra damage, turning into a critical hit once enough are stored.
 */
public final class PentCut extends PairAbility<PentCut.Config> {
  private final Map<UUID, Bank> banks = playerState();
  private final Map<UUID, FxAttach> pips = playerState();
  private final Subscription blocks;

  public PentCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
    blocks = MirrorGuard.onBlocked(this::blocked);
  }

  /** The blows stored, the milliseconds of the last block, and the dispatch of that block. */
  private record Bank(int blows, long stamp, long dispatch) {
  }

  /** One unload: the sword hit that spends the bank. */
  private record Unload(EntityDamageByEntityEvent hit, int blows) {
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    blocks.cancel();
    pips.values().forEach(FxAttach::end);
    pips.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxBlowsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerBlowByLevel, level), 1), 2);
  }

  /** The blows the player holds now; 0 once the keep window has run out. */
  public int stored(PlayerRef player) {
    Bank bank = banks.get(player.uuid());
    return bank == null || expired(bank) ? 0 : bank.blows();
  }

  private boolean expired(Bank bank) {
    return AdaptApi.clock().millis() - bank.stamp() > getConfig().keepMillis;
  }

  private boolean counts(PlayerRef defender, LivingRef attacker) {
    if (attacker.uuid().equals(defender.uuid())) {
      return false;
    }
    if (attacker instanceof PlayerRef rival) {
      return !defender.isOnTeamWith(rival);
    }
    return !Mutations.farmed(defender, attacker);
  }

  private void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    int level = getActiveLevel(defender);
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (level <= 0 || attacker == null || !counts(defender, attacker)) {
      return;
    }
    Bank held = banks.get(defender.uuid());
    if (held != null && held.dispatch() == hit.dispatchId()) {
      return;
    }
    int cap = byLevel(getConfig().maxBlowsByLevel, level);
    int blows = Math.min(cap, (held == null || expired(held) ? 0 : held.blows()) + 1);
    banks.put(defender.uuid(), new Bank(blows, AdaptApi.clock().millis(), hit.dispatchId()));
    addStat(defender, "swords.pent-cut.stored", 1);
    showPips(defender, blows, cap);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    int blows = stored(player);
    if (blows <= 0) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat != null) {
      fire(player, combat.target(), combat.target().location(), Mutations.farmed(player, combat.target()), new Unload(e, blows));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Unload unload = context(Unload.class);
    PlayerRef player = use.player();
    if (unload == null || banks.remove(player.uuid()) == null) {
      return Outcome.MISSED;
    }
    EntityDamageByEntityEvent hit = unload.hit();
    int level = use.level();
    boolean crit = unload.blows() >= getConfig().critAt;
    hit.setDamage(hit.damage() + unload.blows() * byLevel(getConfig().damagePerBlowByLevel, level));
    if (crit && !CritMarks.isCritical(hit)) {
      hit.setDamage(hit.damage() * getConfig().critMultiplier);
    }
    if (crit) {
      CritMarks.mark(hit);
    }
    endPips(player);
    addStat(player, "swords.pent-cut.unloaded", unload.blows());
    cue(hit.entity().location().add(0, 1D, 0), new FxCue(SwordsPairCues.PENT_CUT, FxArgs.builder().flag("release", true)
        .integer("blows", unload.blows()).flag("crit", crit).vector("direction", player.location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.CRIT, 6 + 4 * unload.blows(), 0.3D, 0.3D, 0.3D, 0.3D, 0D)
            .chord(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.9F, crit ? 0.8F : 1.1F, Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1.4F));
    return Outcome.QUIET;
  }

  private void showPips(PlayerRef player, int blows, int cap) {
    long ticks = Math.max(1L, getConfig().keepMillis / 50L);
    FxArgs args = FxArgs.builder().integer("blows", blows).integer("cap", cap).integer("ticks", (int) ticks).build();
    FxAttach attach = pips.get(player.uuid());
    if (attach != null && attach.active()) {
      attach.update(args);
    } else {
      attach = Fx.attach(this, player, new FxCue(SwordsPairCues.PENT_CUT, args), FxKind.AESTHETIC, player);
      if (attach.active()) {
        pips.put(player.uuid(), attach);
      }
    }
    AdaptApi.scheduler().runEntity(player, () -> fade(player), ticks + 1L);
    cue(FxAnchors.shield(player, Hand.OFF_HAND), new FxCue(SwordsPairCues.PENT_CUT, FxArgs.builder().flag("store", true)
        .integer("blows", blows).integer("cap", cap).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.particle(Particles.CRIT, 3, 0.1D, 0.1D, 0.1D, 0.1D, 0D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.0F + 0.1F * blows));
  }

  private void fade(PlayerRef player) {
    Bank bank = banks.get(player.uuid());
    if (bank != null && expired(bank)) {
      banks.remove(player.uuid());
    }
    if (stored(player) <= 0) {
      endPips(player);
    }
  }

  private void endPips(PlayerRef player) {
    FxAttach attach = pips.remove(player.uuid());
    if (attach != null) {
      attach.end();
    }
  }

  @ConfigDescription("Each hit your shield blocks stores a blow; your next sword hit spends them all as extra damage and is a critical at enough blows.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blows stored at levels 1, 2 and 3.", impact = "Higher values let a longer guard store a bigger cut.")
    int[] maxBlowsByLevel = {3, 4, 5};
    @ConfigDoc(value = "Extra damage each stored blow adds to the sword hit at levels 1, 2 and 3.", impact = "Higher values make the unload hit harder.")
    double[] damagePerBlowByLevel = {2.5D, 3D, 3.5D};
    @ConfigDoc(value = "Stored blows from which the unload hit is a critical.", impact = "Lower values make smaller banks critical.")
    int critAt = 3;
    @ConfigDoc(value = "Damage multiplier of the critical unload, as a vanilla critical hit.", impact = "Higher values make the critical hit harder.")
    double critMultiplier = 1.5D;
    @ConfigDoc(value = "How long blows are kept after the last block, in milliseconds.", impact = "Higher values give more time to strike.")
    long keepMillis = 6000L;
  }
}
