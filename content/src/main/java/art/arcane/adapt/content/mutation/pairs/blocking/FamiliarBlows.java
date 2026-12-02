package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility.Guard;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Chronos, third ability: in Bastion Stance, as Deja Vu remembers hits, every hit an attacker lands
 * or you block is remembered, so each time it breaks through it deals less.
 */
public final class FamiliarBlows extends PairAbility<FamiliarBlows.Config> {
  private final Map<UUID, Map<UUID, Seen>> memory = playerState();

  public FamiliarBlows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutPerHitByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().mostCut, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    LivingRef attacker = BlockingParry.attacker(e.damager());
    if (!(e.entity() instanceof PlayerRef p) || attacker == null || !Guard.inStance(p) || getActiveLevel(p) <= 0 || !usable()) {
      return;
    }
    long now = System.currentTimeMillis();
    Map<UUID, Seen> seen = memory.computeIfAbsent(p.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    Seen before = seen.get(attacker.uuid());
    int times = before == null || now - before.at() > getConfig().memoryMillis ? 0 : before.times();
    seen.put(attacker.uuid(), new Seen(Math.min(getConfig().mostRemembered, times + 1), now));
    if (seen.size() > getConfig().mostRemembered * 8) {
      seen.entrySet().removeIf((Map.Entry<UUID, Seen> entry) -> now - entry.getValue().at() > getConfig().memoryMillis);
    }
    if (times > 0 && BlockingShields.blocker(this, e) == null) {
      fire(p, attacker, null, false, new Breakthrough(e, times));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Breakthrough hit = context(Breakthrough.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    double cut = Math.min(getConfig().mostCut, hit.times() * byLevel(getConfig().cutPerHitByLevel, use.level()));
    hit.hit().setDamage(hit.hit().damage() * (1D - cut));
    LivingRef attacker = BlockingParry.attacker(hit.hit().damager());
    if (attacker != null) {
      GuardFx.accent(this, attacker, BlockingDeclarations.CUE_AFTERIMAGE, GuardFx.args("solid", cut / getConfig().mostCut),
          use.player());
    }
    return Outcome.INSTANT;
  }

  private record Seen(int times, long at) {
  }

  private record Breakthrough(EntityDamageByEntityEvent hit, int times) {
  }

  @ConfigDescription("In Bastion Stance an attacker you have seen before deals less each time it breaks through.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage cut per remembered hit at levels 1, 2 and 3.", impact = "Higher values blunt repeat attackers faster.")
    double[] cutPerHitByLevel = {0.05D, 0.1D, 0.15D};
    @ConfigDoc(value = "Largest cut, however often the attacker was seen.", impact = "Higher values let the stance shrug off more.")
    double mostCut = 0.6D;
    @ConfigDoc(value = "How long an attacker is remembered after its last hit, in milliseconds.", impact = "Higher values remember across longer fights.")
    long memoryMillis = 15_000L;
    @ConfigDoc(value = "Most hits remembered for one attacker.", impact = "Caps the memory.")
    int mostRemembered = 10;
  }
}
