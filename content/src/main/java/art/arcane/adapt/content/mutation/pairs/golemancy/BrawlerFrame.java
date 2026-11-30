package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Unarmed, first ability: each iron golem builds a combo of its own punches, and the last punch of a
 * run hurls the target as Grapple does.
 */
public final class BrawlerFrame extends PairAbility<BrawlerFrame.Config> {
  private final Map<UUID, Combo> combos = new ConcurrentHashMap<>();

  public BrawlerFrame(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().punchesByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    combos.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.hit(e, true);
    if (hit == null || hit.golem().body() != GolemBody.IRON || hit.other() instanceof PlayerRef) {
      return;
    }
    int level = getActiveLevel(hit.owner());
    if (level <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    UUID golem = hit.golem().id();
    Combo before = combos.get(golem);
    int count = before == null || now - before.at() > getConfig().comboWindowMillis ? 1 : before.count() + 1;
    if (count < byLevel(getConfig().punchesByLevel, level)) {
      combos.put(golem, new Combo(count, now));
      return;
    }
    combos.remove(golem);
    if (combos.size() > 256) {
      combos.values().removeIf((Combo combo) -> now - combo.at() > getConfig().comboWindowMillis);
    }
    fire(hit.owner(), hit.other(), hit.other().location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    Golems.Hit hit = context(Golems.Hit.class);
    LivingRef target = use.target();
    if (hit == null || target == null || !canPVE(use.player(), target)) {
      return Outcome.MISSED;
    }
    Vec3 away = target.location().position().subtract(hit.body().location().position());
    Vec3 flat = new Vec3(away.x(), 0D, away.z());
    Vec3 push = flat.length() < 1.0E-3D ? Vec3.ZERO : flat.normalize().multiply(getConfig().hurlSpeed);
    Vec3 hurl = push.add(0D, getConfig().hurlLift, 0D);
    AdaptApi.scheduler().runEntity(target, () -> target.setVelocity(hurl));
    fx(target.location().add(0, 1, 0), FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.CRIT, 12, 0.4D);
    return Outcome.INSTANT;
  }

  private record Combo(int count, long at) {
  }

  @ConfigDescription("Your iron golems build combos of their own punches and hurl the target on the last one.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Golem punches in a run before the last one hurls the target, at levels 1, 2 and 3.", impact = "Lower values hurl more often.")
    int[] punchesByLevel = {6, 5, 4};
    @ConfigDoc(value = "Longest pause between two punches that keeps the run going, in milliseconds.", impact = "Higher values keep combos alive through slower fights.")
    long comboWindowMillis = 4_000L;
    @ConfigDoc(value = "Sideways speed of the hurl.", impact = "Higher values throw targets farther.")
    double hurlSpeed = 1.1D;
    @ConfigDoc(value = "Upward speed of the hurl.", impact = "Higher values throw targets higher.")
    double hurlLift = 0.5D;
  }
}
