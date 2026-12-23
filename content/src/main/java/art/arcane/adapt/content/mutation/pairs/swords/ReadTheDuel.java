package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosDejaVu;
import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Chronos, third ability: in a duel, a blow from your foe that Deja Vu remembers can be read with
 * bottled time. A mob's blow is cancelled, a boss's or player's is cut, and Riposte Window arms for the answer (or
 * your next sword hit is a critical without it).
 */
public final class ReadTheDuel extends PairAbility<ReadTheDuel.Config> {
  private static final double CLOCK_STANDOFF = 0.6D;

  private final Map<UUID, Long> critUntil = playerState();

  public ReadTheDuel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("repeater"));
    requires(ChronosDejaVu.ID, SwordsDuelistsFocus.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().bottleSecondsPerRead * 1000D, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().playerCutByLevel, level), 0), 2);
    statLore(v, Format.pc(getConfig().bossCut, 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.entity() instanceof PlayerRef victim) {
      read(e, victim);
    }
    if (!critUntil.isEmpty() && e.damager() instanceof PlayerRef attacker) {
      answer(e, attacker);
    }
  }

  private void read(EntityDamageByEntityEvent e, PlayerRef victim) {
    if (getActiveLevel(victim) <= 0 || SwordsKit.level(victim, ChronosDejaVu.ID) <= 0) {
      return;
    }
    LivingRef attacker = DuelHelpers.attacker(e);
    LivingRef foe = attacker == null ? null : DuelHelpers.duelFoe(victim);
    ChronosDejaVu dejaVu = PairAbility.owned(ChronosDejaVu.ID, ChronosDejaVu.class);
    if (foe == null || !foe.uuid().equals(attacker.uuid()) || dejaVu == null
        || !dejaVu.remembers(victim, e.cause(), System.currentTimeMillis())) {
      return;
    }
    fire(victim, foe, victim.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    LivingRef foe = DuelHelpers.attacker(e);
    if (foe == null || e.damage() <= 0D || !ChronoTimeBottle.spendCarried(player, getConfig().bottleSecondsPerRead)) {
      return Outcome.MISSED;
    }
    ChronosDejaVu.skip(e);
    if (TargetRules.isBoss(foe)) {
      e.setDamage(e.damage() * (1D - getConfig().bossCut));
    } else if (foe instanceof PlayerRef) {
      e.setDamage(e.damage() * (1D - byLevel(getConfig().playerCutByLevel, use.level())));
    } else {
      e.setCancelled(true);
    }
    boolean riposte = SwordsKit.armRiposte(player, getConfig().riposteMillis);
    if (!riposte) {
      critUntil.put(player.uuid(), System.currentTimeMillis() + getConfig().riposteMillis);
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    readFx(player, foe, riposte);
    return Outcome.QUIET;
  }

  /** Without Riposte Window the answer is the next sword hit landing as a critical. */
  private void answer(EntityDamageByEntityEvent e, PlayerRef player) {
    Long until = critUntil.get(player.uuid());
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      critUntil.remove(player.uuid());
      return;
    }
    if (resolveMeleeContext(e, ItemKinds::isSword) == null) {
      return;
    }
    critUntil.remove(player.uuid());
    if (!CritMarks.isCritical(e)) {
      e.setDamage(e.damage() * getConfig().critMultiplier);
      CritMarks.mark(e);
    }
  }

  private void readFx(PlayerRef player, LivingRef foe, boolean riposte) {
    Vec3 chest = foe.location().add(0D, 1D, 0D).position();
    Vec3 line = player.location().position().subtract(foe.location().position());
    Vec3 flat = new Vec3(line.x(), 0D, line.z());
    // The clock face stands off the foe's body, or the body hides it.
    Vec3 weapon = flat.lengthSquared() < 1.0E-4D ? chest
        : chest.add(flat.normalize().multiply(Math.min(CLOCK_STANDOFF, flat.length() / 2D)));
    cue(foe.location().add(0D, 1D, 0D), new FxCue(SwordsDeclarations.CUE_READ_THE_DUEL, FxArgs.builder()
            .vector("foe", weapon).flag("riposte", riposte).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.7F), 6, 0D, 0D, 0D, 0.2D, 0D)
            .sound(Sounds.BLOCK_NOTE_BLOCK_BELL, 0.4F, 1.4F));
  }

  @ConfigDescription("In a duel, a blow Deja Vu remembers can be read with bottled time: it misses and your riposte opens.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stored seconds one read takes from a chrono bottle.", impact = "Higher values drain bottles faster.")
    double bottleSecondsPerRead = 3D;
    @ConfigDoc(value = "How much a read blow from a player is cut at levels 1, 2 and 3, as a share of its damage.", impact = "Higher values blunt player blows further.")
    double[] playerCutByLevel = {0.25D, 0.35D, 0.45D};
    @ConfigDoc(value = "How much a read blow from a boss is cut, as a share of its damage.", impact = "Higher values blunt boss blows further.")
    double bossCut = 0.5D;
    @ConfigDoc(value = "Milliseconds Riposte Window stays armed after a read, or the critical answer waits without it.", impact = "Higher values give more time to answer.")
    long riposteMillis = 2_000L;
    @ConfigDoc(value = "Damage multiplier of the critical answer when Riposte Window is not learned.", impact = "Higher values punish the foe harder.")
    double critMultiplier = 1.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
