package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Swords, second ability: whatever hits an ally beside your raised shield (another player, your pet or
 * golem, or a villager) is marked for your sword.
 */
public final class InterposedMark extends ShieldAbility<InterposedMark.Config> {
  private static final Rgb SIGIL = Rgb.of(0xD9DEE8);
  private final Map<UUID, Mark> marks = playerState();

  public InterposedMark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"), Hook.INTERPOSE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().markMillis, 1), 2);
  }

  @Override
  protected void onInterpose(PlayerRef guard, LivingRef ally, EntityDamageEvent hit, double redirected) {
    if (hit instanceof EntityDamageByEntityEvent byEntity) {
      LivingRef attacker = BlockingParry.attacker(byEntity.damager());
      if (attacker != null && !attacker.uuid().equals(guard.uuid())) {
        fire(guard, attacker, null, false);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    if (attacker == null || !attacker.isValid()) {
      return Outcome.MISSED;
    }
    marks.put(use.player().uuid(), new Mark(attacker.uuid(), System.currentTimeMillis() + getConfig().markMillis));
    if (!GuardFx.outline("blocking-interposed-mark", use.player(), attacker, SIGIL, (int) (getConfig().markMillis / 50L))) {
      fx(attacker.location().add(0, attacker.height() + 0.3D, 0), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player())
          .particle(Particles.CRIT, 8, 0, 0.2D, 0.1D, 0.2D, 0.05D);
    }
    return Outcome.lasting(attacker, (int) (getConfig().markMillis / 50L));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef striker) || AbilityDamage.fixed(e)) {
      return;
    }
    Mark mark = marks.get(striker.uuid());
    if (mark == null || !mark.target().equals(e.entity().uuid())) {
      return;
    }
    if (System.currentTimeMillis() > mark.until()) {
      marks.remove(striker.uuid());
      return;
    }
    int level = getActiveLevel(striker);
    if (level > 0 && usable() && ItemKinds.isSword(striker.inventory().mainHand())) {
      e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, level)));
    }
  }

  private record Mark(UUID target, long until) {
  }

  @ConfigDescription("Hits on an ally or villager beside your raised shield mark the attacker; your sword hits on it deal more for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra sword damage on the marked attacker at levels 1, 2 and 3.", impact = "Higher values make the answer hit harder.")
    double[] bonusByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "How long a mark lasts, in milliseconds.", impact = "Higher values give more time to answer.")
    long markMillis = 5_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{9000L, 7000L, 5000L};
    }
  }
}
