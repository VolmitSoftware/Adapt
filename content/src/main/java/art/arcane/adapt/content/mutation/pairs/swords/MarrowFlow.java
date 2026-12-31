package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Swords leading Trag'Oul, third ability: a hit your Marrow Armor bones take does not end your Blade Flow; the
 * stacks you held come back as soon as Tempest Flow drops them.
 */
public final class MarrowFlow extends PairAbility<MarrowFlow.Config> {
  private static final Id BONE = Id.minecraft("bone");

  private final Map<UUID, Before> before = new ConcurrentHashMap<>();

  public MarrowFlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(TempestFlow.ID, TragoulMarrowArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int kept = byLevel(getConfig().keptStacksByLevel, level);
    statLore(v, kept >= getConfig().allStacks ? "All" : String.valueOf(kept), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void record(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    int stacks = SwordsKit.flowStacks(player);
    if (stacks <= 0) {
      before.remove(player.uuid());
      return;
    }
    before.put(player.uuid(), new Before(stacks, bones(player)));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Before held = before.remove(player.uuid());
    if (held == null || e.isCancelled() || bones(player) >= held.bones()) {
      return;
    }
    fire(player, null, player.location(), false, held);
  }

  @Override
  public Outcome run(BlockUse use) {
    Before held = context(Before.class);
    PlayerRef player = use.player();
    TempestFlow flow = SwordsKit.tempestFlow(player);
    if (held == null || flow == null) {
      return Outcome.MISSED;
    }
    int kept = Math.min(held.stacks(), byLevel(getConfig().keptStacksByLevel, use.level()));
    AdaptApi.scheduler().runEntity(player, () -> restore(player, kept), 1L);
    cue(player.location().add(0, 1, 0), FxCue.of(SwordsDeclarations.CUE_MARROW_FLOW), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.WHITE_ASH, 8, 0.3D, 0.5D, 0.3D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  private void restore(PlayerRef player, int kept) {
    TempestFlow flow = SwordsKit.tempestFlow(player);
    if (flow == null || !player.isOnline() || player.isDead()) {
      return;
    }
    int cap = SwordsKit.flowCap(player);
    long now = System.currentTimeMillis();
    for (int i = SwordsKit.flowStacks(player); i < kept; i++) {
      flow.flow.build(player, cap, getConfig().flowWindowMillis, now);
    }
  }

  private static int bones(PlayerRef player) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && BONE.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  private record Before(int stacks, int bones) {
  }

  @ConfigDescription("A hit your Marrow Armor bones take does not end your Blade Flow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blade Flow stacks kept through an absorbed hit, at levels 1, 2 and 3.", impact = "Higher values keep more of the flow.")
    int[] keptStacksByLevel = {1, 2, 99};
    @ConfigDoc(value = "Kept stack count at or above which the stat line reads as all stacks.", impact = "Only changes how the stat line reads.")
    int allStacks = 99;
    @ConfigDoc(value = "Milliseconds the restored stacks last without a new hit; match Tempest Flow's window.", impact = "Higher values give more time to keep the flow going.")
    long flowWindowMillis = 4_500L;
  }
}
