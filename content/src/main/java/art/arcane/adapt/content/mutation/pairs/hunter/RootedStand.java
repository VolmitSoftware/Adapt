package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismRootedFooting;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Hunter leading Herbalism, third ability: a hit on growing ground gives Hunter's Resistance one level higher and longer. */
public final class RootedStand extends PairAbility<RootedStand.Config> {
  private final Set<UUID> resisting = ConcurrentHashMap.newKeySet();

  public RootedStand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("moss_block"));
    requires(HunterResistance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level), 2) + "x", 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && player.hasEffect(HunterKit.RESISTANCE)) {
      resisting.add(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player == null || resisting.remove(player.uuid())) {
      return;
    }
    if (HunterKit.reacts(player, HunterResistance.ID) && player.hasEffect(HunterKit.RESISTANCE)
        && HerbalismRootedFooting.NATURE_GROUND.contains(player.world().blockAt(player.location()).relative(BlockFace.DOWN).type())) {
      fire(player, null, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!HunterKit.boost(player, HunterKit.RESISTANCE, 1, byLevel(getConfig().lengthByLevel, use.level()), 0)) {
      return Outcome.MISSED;
    }
    cue(player.location(), FxCue.of(HunterPairCues.ROOTED_STAND), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
        .particle(Particles.HAPPY_VILLAGER, 6, 0.3D, 0.1D, 0.3D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A hit on farmland, grass or moss gives Hunter's Resistance one level higher and longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as long the resistance lasts at levels 1, 2 and 3.", impact = "Higher values keep you rooted longer.")
    double[] lengthByLevel = {1.25D, 1.5D, 2D};
  }
}
