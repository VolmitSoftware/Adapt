package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterLuck;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Excavation, third ability: for a while after a hit, Hunter's Luck gives sand and gravel you dig an
 * extra treasure roll.
 */
public final class LuckySifting extends PairAbility<LuckySifting.Config> {
  private static final Set<String> SIFTED = Set.of("sand", "red_sand", "gravel", "suspicious_sand", "suspicious_gravel");
  private final Map<UUID, Long> lucky = playerState();

  public LuckySifting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
    requires(HunterLuck.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().windowMillis, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && HunterKit.reacts(player, HunterLuck.ID) && player.modifier(Attributes.LUCK,
        AdaptAttributeService.get().modifierKey(HunterLuck.ID.toString(), "luck")) != null) {
      lucky.put(player.uuid(), System.currentTimeMillis() + getConfig().windowMillis);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    Long until = lucky.get(e.player().uuid());
    if (!e.isCancelled() && until != null && until >= System.currentTimeMillis() && e.block().type().isMinecraft()
        && SIFTED.contains(e.block().type().path())) {
      fire(e.player(), null, e.block().center(), Mutations.farmed(e.block()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (use.at() == null || use.at().world() == null || getConfig().treasures.length == 0
        || random.nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Id treasure = Id.parse(getConfig().treasures[random.nextInt(getConfig().treasures.length)]);
    use.at().world().dropItemNaturally(use.at().position(), AdaptApi.platform().host().items().create(treasure));
    cue(use.at().add(0.5D, 0.5D, 0.5D), FxCue.of(HunterPairCues.LUCKY_SIFTING), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("After a lucky hit, sand and gravel you dig get an extra treasure roll for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra treasure chance per block at levels 1, 2 and 3. 0.02 is 2 points.", impact = "Higher values sift up more treasure.")
    double[] chanceByLevel = {0.02D, 0.04D, 0.06D};
    @ConfigDoc(value = "How long the luck lasts after the hit, in milliseconds.", impact = "Higher values give you longer to dig.")
    long windowMillis = 60_000L;
    @ConfigDoc(value = "Treasures the extra roll picks from.", impact = "Changing the list changes what sifting finds.")
    String[] treasures = {"minecraft:gold_nugget", "minecraft:iron_nugget", "minecraft:flint", "minecraft:emerald",
        "minecraft:amethyst_shard", "minecraft:prismarine_crystals"};
  }
}
