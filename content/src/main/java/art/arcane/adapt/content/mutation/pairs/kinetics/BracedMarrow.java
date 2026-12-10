package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Tragoul, third ability: a hit during a Quake Guard brace is taken by Marrow Armor without spending a bone. */
public final class BracedMarrow extends PairAbility<BracedMarrow.Config> {
  private static final Id BONE = Id.minecraft("bone");
  private final Map<UUID, Integer> freeLeft = playerState();
  private final Map<UUID, Integer> bonesBefore = playerState();

  public BracedMarrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
    requires(TragoulMarrowArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().freeAbsorbsByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      freeLeft.put(p.uuid(), byLevel(getConfig().freeAbsorbsByLevel, getActiveLevel(p)));
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && freeLeft.getOrDefault(p.uuid(), 0) > 0 && KineticsKit.quakeBraced(p)
        && KineticsKit.learned(TragoulMarrowArmor.ID, p) > 0) {
      bonesBefore.put(p.uuid(), bones(p));
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }
    Integer before = bonesBefore.remove(p.uuid());
    if (before != null && bones(p) < before) {
      fire(p, null, p.location(), false, before - bones(p));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Integer spent = context(Integer.class);
    PlayerRef p = use.player();
    int left = freeLeft.getOrDefault(p.uuid(), 0);
    if (spent == null || spent <= 0 || left <= 0) {
      return Outcome.MISSED;
    }
    freeLeft.put(p.uuid(), left - 1);
    ItemRef bones = AdaptApi.platform().host().items().create(BONE, spent);
    if (FlyInPort.current().available() && FlyInPort.current().fly(bones, p.location().add(0D, 0.4D, 0D), p,
        new FlyInSpec(Math.min(6, spent), 10, 0.8D, null))) {
      AdaptApi.scheduler().runEntity(p, () -> refund(p, spent), 10L);
      return Outcome.INSTANT;
    }
    refund(p, spent);
    return Outcome.INSTANT;
  }

  private static void refund(PlayerRef p, int spent) {
    if (!p.isOnline()) {
      return;
    }
    for (ItemRef extra : p.inventory().addItem(AdaptApi.platform().host().items().create(BONE, spent))) {
      p.world().dropItem(p.location().position(), extra);
    }
  }

  private static int bones(PlayerRef p) {
    int count = 0;
    for (ItemRef item : p.inventory().contents()) {
      if (item != null && BONE.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  @ConfigDescription("A hit during a Quake Guard brace is taken by Marrow Armor without spending a bone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Free Marrow Armor absorbs per brace at levels 1, 2 and 3.", impact = "Higher values save more bones per smash.")
    int[] freeAbsorbsByLevel = {1, 1, 2};
  }
}
