package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Taming, third ability: chopping logs coats your nearest pet in bark. It gets Bark Hide's absorption,
 * one stack per so many logs, which it loses as it takes hits.
 */
public final class BarkCoat extends PairAbility<BarkCoat.Config> {
  private static final int MAX_COATED = 256;
  private static final String SLOT = "coat";
  private static final double POINTS_PER_STACK = 4D;
  private final Map<UUID, Integer> logs = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> coated = new ConcurrentHashMap<>();

  public BarkCoat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("birch_log"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, byLevel(getConfig().logsPerStackByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || !ItemKinds.isAxe(player.inventory().mainHand()) || !ItemKinds.isLog(e.block().type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()));
  }

  /** A coated pet that takes a hit sheds the plate the hit cost it. */
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (coated.isEmpty() || !(e.entity() instanceof LivingRef pet)) {
      return;
    }
    UUID owner = coated.get(pet.uuid());
    PlayerRef player = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (player == null) {
      coated.remove(pet.uuid());
      return;
    }
    int before = (int) Math.round(pet.absorption() / POINTS_PER_STACK);
    AdaptApi.scheduler().runEntity(pet, () -> {
      int plates = (int) Math.round(pet.absorption() / POINTS_PER_STACK);
      if (plates >= before) {
        return;
      }
      AxeFidelity.layer(pet, AxesDeclarations.LAYER_BARK, plates, (int) getConfig().holdTicks);
      AxesKit.cue(this, pet, AxesDeclarations.CUE_BARK_SHED, FxArgs.EMPTY, FxPriority.COMBAT, player, () -> {
      });
      if (plates <= 0) {
        coated.remove(pet.uuid());
      }
    }, 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    logs.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int chopped = logs.merge(player.uuid(), 1, Integer::sum);
    if (chopped < byLevel(getConfig().logsPerStackByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<LivingRef> pets = Pets.near(player, player.location(), getConfig().petRange);
    if (pets.isEmpty()) {
      return Outcome.MISSED;
    }
    logs.remove(player.uuid());
    LivingRef pet = pets.get(0);
    double cap = byLevel(getConfig().stacksByLevel, use.level()) * POINTS_PER_STACK;
    double next = Math.min(cap, pet.absorption() + POINTS_PER_STACK);
    AdaptAttributeService.get().applyTimed(pet, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, cap,
        AttributeOperation.ADD_VALUE, getConfig().holdTicks);
    pet.setAbsorption(next);
    if (coated.size() > MAX_COATED) {
      coated.clear();
    }
    coated.put(pet.uuid(), player.uuid());
    AxeFidelity.layer(pet, AxesDeclarations.LAYER_BARK, (int) Math.round(next / POINTS_PER_STACK), (int) getConfig().holdTicks);
    if (use.at() != null) {
      Loc from = use.at().add(0.5D, 0.5D, 0.5D);
      Loc to = pet.location().add(0D, pet.height() * 0.6D, 0D);
      AxesKit.cue(this, from, AxesDeclarations.CUE_BARK_FLAKE, FxArgs.builder()
          .number("x", to.x() - from.x()).number("y", to.y() - from.y()).number("z", to.z() - from.z()).build(),
          FxPriority.TRAIL, player, () -> {
          });
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Chopping logs coats your nearest pet in Bark Hide absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most bark stacks a pet holds at levels 1, 2 and 3; each is two hearts.", impact = "Higher values pad pets more.")
    int[] stacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Logs per stack at levels 1, 2 and 3.", impact = "Lower values coat pets faster.")
    int[] logsPerStackByLevel = {8, 6, 4};
    @ConfigDoc(value = "Blocks around you the pet is found in.", impact = "Higher values reach pets farther off.")
    double petRange = 16D;
    @ConfigDoc(value = "Ticks the coat's ceiling lasts after the last stack.", impact = "Higher values keep the coat longer.")
    long holdTicks = 1_200L;
  }
}
