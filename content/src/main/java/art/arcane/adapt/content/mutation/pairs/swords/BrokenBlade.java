package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Swords leading Unarmed, third ability: when your sword breaks or leaves your hand mid fight, Combo Chain, which
 * Unbroken Combo carries on a mutated line, starts with stacks on it.
 */
public final class BrokenBlade extends PairAbility<BrokenBlade.Config> {
  private final Map<UUID, Long> fighting = new ConcurrentHashMap<>();

  public BrokenBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stick"));
    requires(UnarmedComboChain.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.damager() instanceof PlayerRef attacker && getActiveLevel(attacker) > 0) {
      fighting.put(attacker.uuid(), System.currentTimeMillis());
    }
    if (e.entity() instanceof PlayerRef victim && getActiveLevel(victim) > 0) {
      fighting.put(victim.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemBreakEvent e) {
    lost(e.player(), e.item());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    if (!e.isCancelled()) {
      lost(e.player(), e.itemDrop().item());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fighting.remove(e.player().uuid());
  }

  private void lost(PlayerRef player, @Nullable ItemRef item) {
    if (!SwordsKit.isSword(item) || getActiveLevel(player) <= 0) {
      return;
    }
    Long lastFight = fighting.get(player.uuid());
    if (lastFight == null || System.currentTimeMillis() - lastFight > getConfig().fightMillis) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    UnbrokenCombo combo = PairAbility.owned(UnbrokenCombo.ID, UnbrokenCombo.class);
    if (combo == null || !combo.isEnabled() || SwordsKit.level(player, UnarmedComboChain.ID) <= 0) {
      return Outcome.MISSED;
    }
    int stacks = byLevel(getConfig().stacksByLevel, use.level());
    long now = System.currentTimeMillis();
    if (combo.combo.stacks(player, getConfig().comboWindowMillis, now) >= stacks) {
      return Outcome.MISSED;
    }
    int reached = 0;
    for (int i = 0; i < stacks; i++) {
      reached = combo.combo.build(player, stacks, getConfig().comboWindowMillis, now);
    }
    fighting.remove(player.uuid());
    UnarmedComboChain.feedback(this, player, player.location().add(0, 1, 0), reached, stacks);
    cue(player.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_BROKEN_BLADE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 8, 0.3D, 0.3D, 0.3D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Losing your sword mid fight starts Combo Chain with stacks on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Combo Chain stacks you start with at levels 1, 2 and 3.", impact = "Higher values make your fists hit harder at once.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "How long after your last hit given or taken you still count as fighting, in milliseconds.", impact = "Higher values let a sword lost later still ready your fists.")
    long fightMillis = 5_000L;
    @ConfigDoc(value = "How long the head start shows on the combo timer, in milliseconds.", impact = "Display only; Combo Chain's own window keeps the stacks.")
    long comboWindowMillis = 3_000L;
  }
}
