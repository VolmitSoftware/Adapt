package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Chronos, second ability: hostile mobs held in your Frozen Moment field bleed into you every second,
 * and one that dies inside bursts in a Plague Nova that reaches the whole field.
 */
public final class KillingJar extends PairAbility<KillingJar.Config> {
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id RESONATE = Id.minecraft("block.amethyst_block.resonate");
  private static final Id DRINK = Id.minecraft("entity.generic.drink");
  private static final Rgb RED = new Rgb(150, 15, 25);

  private final Map<UUID, Field> fields = new ConcurrentHashMap<>();

  public KillingJar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
    requires(FrozenMoment.ID, CrimsonTide.ID, PlagueNova.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainPerSecondByLevel, level), 1), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    FrozenMoment.listen(getId(), new FrozenMoment.FieldListener() {
      @Override
      public void opened(PlayerRef owner, int level, Loc center, double radius, int ticks) {
        if (isEnabled() && getActiveLevel(owner) > 0) {
          fields.put(owner.uuid(), new Field(center, radius));
        }
      }

      @Override
      public void tick(PlayerRef owner, Loc center, double radius, List<LivingRef> inside) {
        if (isEnabled() && getActiveLevel(owner) > 0) {
          fields.put(owner.uuid(), new Field(center, radius));
          fire(owner, null, center, false, new Held(center, inside));
        }
      }

      @Override
      public void closed(PlayerRef owner) {
        fields.remove(owner.uuid());
      }
    });
  }

  @Override
  public void unregister() {
    fields.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void quit(PlayerQuitEvent e) {
    fields.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Held held = context(Held.class);
    PlayerRef player = use.player();
    if (held == null) {
      return Outcome.MISSED;
    }
    List<LivingRef> drained = new ArrayList<>();
    for (LivingRef mob : held.inside()) {
      if (hostile(mob) && canDamageTarget(player, mob)) {
        drained.add(mob);
      }
    }
    if (drained.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc owner = player.location();
    drained.sort(Comparator.comparingDouble((LivingRef mob) -> mob.location().distanceSquared(owner)));
    double damage = byLevel(getConfig().drainPerSecondByLevel, use.level()) * getConfig().pulseSeconds;
    int count = Math.min(getConfig().maxDrained, drained.size());
    for (int i = 0; i < count; i++) {
      drain(player, drained.get(i), damage, i == 0);
    }
    return Outcome.QUIET;
  }

  private static boolean hostile(LivingRef mob) {
    return !(mob instanceof PlayerRef) && !mob.isDead() && (mob.has(EntityTrait.ENEMY) || mob.has(EntityTrait.MONSTER));
  }

  private void drain(PlayerRef player, LivingRef target, double damage, boolean voiced) {
    boolean farmed = Mutations.farmed(player, target);
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead() || !AdaptationDamageTargets.allows(target, false)
          || !canDamageTarget(player, target)) {
        return;
      }
      double before = target.health();
      AbilityDamage.dealAs(target, damage, MAGIC, player);
      double lost = Math.max(0D, before - (target.isDead() ? 0D : target.health()));
      motes(player, target, voiced);
      if (lost > 0D && !farmed) {
        AdaptApi.scheduler().runEntity(player, () -> ThornsHits.heal(player, lost, true));
      }
    });
  }

  /** A mob that dies in your field bursts in a Plague Nova from the field's middle, wide enough to reach all of it. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef corpse = e.entity();
    if (killer == null || corpse instanceof PlayerRef || getActiveLevel(killer) <= 0) {
      return;
    }
    Field field = fields.get(killer.uuid());
    PlagueNova plague = PairAbility.owned(PlagueNova.ID, PlagueNova.class);
    if (field == null || plague == null || !plague.isEnabled() || plague.getActiveLevel(killer) <= 0
        || !field.center().sameWorld(corpse.location())
        || corpse.location().distanceSquared(field.center()) > field.radius() * field.radius()) {
      return;
    }
    double reach = Math.max(0D, field.radius() - plague.getNovaRadius(plague.getActiveLevel(killer)));
    if (NovaBursts.hold(killer, corpse)) {
      AdaptApi.scheduler().runEntity(killer, () -> {
        NovaBursts.release(killer, field.center(), getConfig().burstFactor, reach);
        ring(killer, field);
      });
    }
  }

  private void motes(PlayerRef player, LivingRef target, boolean voiced) {
    Loc contact = FxAnchors.contact(target, player.location());
    Loc chest = player.location().add(0D, 1D, 0D);
    FxArgs args = TragoulCues.toward(contact, chest).integer("phase", 0).flag("voice", voiced).build();
    TragoulCues.play(this, contact, TragOulDeclarations.CUE_KILLING_JAR, args, FxPriority.TRAIL, player,
        (FxEmitter fx) -> {
          fx.dustBurst(RED, 3, 0.25D, 1F);
          if (voiced) {
            fx.chord(RESONATE, 0.4F, 1.2F, DRINK, 0.25F, 1.2F);
          }
        });
  }

  private void ring(PlayerRef player, Field field) {
    FxArgs args = FxArgs.builder().integer("phase", 1).number("radius", field.radius()).build();
    TragoulCues.play(this, field.center(), TragOulDeclarations.CUE_KILLING_JAR, args, FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.dustRing(RED, Math.min(field.radius(), 12D), 32, 1F).sound(RESONATE, 0.6F, 0.8F));
  }

  private record Field(Loc center, double radius) {
  }

  private record Held(Loc center, List<LivingRef> inside) {
  }

  @ConfigDescription("Hostile mobs held in your Frozen Moment field bleed into you, and one that dies there bursts across the whole field.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained each second from every held mob, at levels 1, 2 and 3.", impact = "Higher values drain and heal faster.")
    double[] drainPerSecondByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most mobs drained at once.", impact = "Higher values drain bigger crowds.")
    int maxDrained = 10;
    @ConfigDoc(value = "Seconds between drain pulses; each pulse drains the per-second amount times this.", impact = "Higher values drain in larger, rarer steps.")
    double pulseSeconds = 1D;
    @ConfigDoc(value = "Damage of the burst from a mob that dies in the field, as a share of a normal Plague Nova's.", impact = "Higher values make the field-wide burst hit harder.")
    double burstFactor = 1.5D;
  }
}
