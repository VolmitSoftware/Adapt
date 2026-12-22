package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophySkinner;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Hunter, second ability: animals your Rancher golems cull count as clean Trophy Skinner kills, so a
 * full pen pays out trophies, and the head roll pays bones for an animal that has no head.
 */
public final class CleanCull extends PairAbility<CleanCull.Config> {
  public CleanCull(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(HunterTrophySkinner.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDeathEvent e) {
    GolemHandle rancher = Golems.of(e.directDamager()).filter((GolemHandle h) -> Golems.runs(h, GolemCoreType.RANCHER)).orElse(null);
    PlayerRef owner = rancher == null ? null : Golems.owner(rancher);
    if (owner == null || e.entity() instanceof PlayerRef || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, e.entity(), e.entity().location(), Mutations.farmed(owner, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    HunterTrophySkinner skinner = PairAbility.owned(HunterTrophySkinner.ID, HunterTrophySkinner.class);
    int level = Golems.level(skinner, use.player());
    if (e == null || level <= 0) {
      return Outcome.MISSED;
    }
    LivingRef victim = e.entity();
    double share = byLevel(getConfig().shareByLevel, use.level());
    ThreadLocalRandom random = ThreadLocalRandom.current();
    HunterTrophies.DropOutcome drops = HunterTrophies.decideDrops(random.nextDouble(), random.nextDouble(),
        skinner.getDropChance(level) * share, skinner.getHeadChance(level) * share);
    boolean paid = false;
    if (drops.trophy()) {
      e.drops().add(HunterTrophies.trophyDrop(victim.type(), 1 + random.nextInt(2)));
      paid = true;
    }
    if (drops.head()) {
      ItemRef head = HunterTrophies.headDrop(victim.type(), !Mutations.farmed(use.player(), victim));
      e.drops().add(head != null ? head : AdaptApi.platform().host().items().create(Id.minecraft("bone"), 1 + random.nextInt(2)));
      paid = true;
    }
    if (paid) {
      cue(victim.location().add(0, 0.3D, 0), FxCue.of(GolemancyDeclarations.CUE_TROPHY_GLINT), FxPriority.AMBIENT, FxKind.AESTHETIC,
          use.player(), (FxEmitter emitter) -> emitter.burst(Particles.WAX_OFF, 6, 0.2D).sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.35F, 1.9F));
    }
    return paid ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Animals your Rancher golems cull roll your Trophy Skinner drops.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Trophy Skinner chances a cull rolls at levels 1, 2 and 3.", impact = "Higher values pay out more trophies.")
    double[] shareByLevel = {0.75D, 0.9D, 1D};
  }
}
