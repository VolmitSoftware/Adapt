package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Unarmed leading Taming, second ability: a mob you throw with Grapple turns your pets on it, their first bites harder. */
public final class TossedToThePack extends HurlAbility<TossedToThePack.Config> {
  private static final Rgb PACK_TINT = new Rgb(214, 160, 82);
  private final Map<UUID, Bite> bites = new ConcurrentHashMap<>();

  public TossedToThePack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().biteBonusByLevel, level), 0), 1);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    List<LivingRef> pets = UnarmedKit.pets(player, player.location(), getConfig().petRadius, UnarmedKit.MAX_CREATURES);
    long now = System.currentTimeMillis();
    bites.values().removeIf((Bite old) -> old.until() < now);
    long until = now + getConfig().biteMillis;
    double bonus = byLevel(getConfig().biteBonusByLevel, use.level());
    if (!pets.isEmpty()) {
      UnarmedFx.cue(this, player, UnarmedDeclarations.cue("pack_call"), FxArgs.EMPTY, player, (FxEmitter fx) -> {
      });
    }
    for (LivingRef pet : pets) {
      if (pet instanceof MobRef mob) {
        mob.setTarget(target);
      }
      UnarmedFx.line("unarmed/tossed_to_the_pack", pet.uuid().toString(), player, pet.eyeLocation(),
          target.eyeLocation(), PACK_TINT, 20);
      bites.put(pet.uuid(), new Bite(target.uuid(), bonus, until));
    }
    return pets.isEmpty() ? Outcome.MISSED : Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void bite(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damager() == null) {
      return;
    }
    Bite bite = bites.get(e.damager().uuid());
    if (bite == null || !bite.target().equals(e.entity().uuid())) {
      return;
    }
    bites.remove(e.damager().uuid());
    if (System.currentTimeMillis() <= bite.until()) {
      e.setDamage(e.damage() * (1D + bite.bonus()));
    }
  }

  private record Bite(UUID target, double bonus, long until) {
  }

  @ConfigDescription("A mob you throw with Grapple turns your pets on it, and their first bites hit harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage of each pet's first bite at levels 1, 2 and 3.", impact = "Higher values make the pack's opening hit harder.")
    double[] biteBonusByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "Blocks around you pets must be to join in.", impact = "Higher values call pets from farther.")
    double petRadius = 16D;
    @ConfigDoc(value = "Time the first bite bonus waits, in milliseconds.", impact = "Higher values give pets longer to reach it.")
    long biteMillis = 6000L;
  }
}
