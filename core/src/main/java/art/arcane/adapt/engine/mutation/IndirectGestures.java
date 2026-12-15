package art.arcane.adapt.engine.mutation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

import static art.arcane.adapt.api.mutation.AbilitySlot.FIRST;
import static art.arcane.adapt.api.mutation.AbilitySlot.SECOND;
import static art.arcane.adapt.api.mutation.AbilitySlot.THIRD;

/** Individually drawn responses for signatures whose main result is indirect or remote. */
final class IndirectGestures {
  private IndirectGestures() {}

  // Delay to bend, start x/y, bend x/y, delay to finish, end x/y. Distances in centimetres, delays in ticks.
  private static Map.Entry<MutationSlot, MutationGesture> draw(String lead, String partner, AbilitySlot ability,
      int rise, int x, int y, int bendX, int bendY, int fall, int endX, int endY) {
    MutationSlot slot = new MutationSlot(new SkillPair(Id.adapt(lead), Id.adapt(partner)), ability);
    return Map.entry(slot, new MutationGesture(new Vec3(x, y, 0), new Vec3(bendX, bendY, 0),
        new Vec3(endX, endY, 0), rise, rise + fall));
  }

  static final Map<MutationSlot, MutationGesture> PATHS = Map.ofEntries(
      draw("agility", "discovery", THIRD, 2, -8, 2, -2, -4, 1, 10, 3), // StudiedDodge

      draw("architect", "blocking", SECOND, 1, -7, -6, -6, 6, 3, 2, 6), // GateGuard
      draw("architect", "discovery", FIRST, 2, 6, -6, 5, 6, 1, -8, 4), // BuiltBulwark
      draw("architect", "discovery", SECOND, 3, -3, -9, -5, 7, 2, 7, 8), // LookoutTower
      draw("architect", "herbalism", THIRD, 1, 8, 8, -3, -4, 2, -6, -2), // HandPick
      draw("architect", "hunter", SECOND, 2, -8, -3, 5, -2, 1, 6, 7), // SnareFence
      draw("architect", "ranged", THIRD, 1, -7, -4, 2, 2, 1, 9, 9), // SignalArrow
      draw("architect", "swords", FIRST, 1, 7, 5, -6, -3, 2, 3, -3), // SharpMasonry
      draw("architect", "taming", THIRD, 3, 10, -1, 1, -5, 1, -6, 4), // ChalkLeash

      draw("axes", "blocking", FIRST, 1, 8, 6, -5, -5, 2, -3, 5), // AxeAndBoard
      draw("axes", "crafting", THIRD, 1, -6, 7, 6, -6, 1, 7, -3), // TinkeredEdge
      draw("axes", "golemancy", SECOND, 2, -6, 4, 1, -4, 3, 11, -3), // OverflowCart
      draw("axes", "golemancy", THIRD, 2, 6, 6, 3, -6, 1, -5, -4), // BarkPlating
      draw("axes", "herbalism", SECOND, 2, -5, 7, 6, 1, 3, -4, -8), // LeafLitter
      draw("axes", "nether", FIRST, 1, -3, 10, 3, -6, 1, 9, -7), // StemFeller
      draw("axes", "pickaxe", FIRST, 1, 2, 9, 0, -8, 1, -9, -4), // FloorBreaker
      draw("axes", "swords", THIRD, 1, 9, 3, 0, -7, 1, -11, 1), // FlowingAxe
      draw("axes", "unarmed", SECOND, 1, -7, -1, 6, 2, 2, -6, -2), // EmptyHanded
      draw("axes", "unarmed", THIRD, 1, 6, -4, -5, 1, 2, 3, 4), // BarkKnuckles

      draw("blocking", "architect", THIRD, 1, 7, 2, -3, -2, 1, 10, 5), // RampartCounter
      draw("blocking", "chronos", SECOND, 1, 6, 7, -5, 0, 3, 0, 4), // SlowedParry
      draw("blocking", "chronos", THIRD, 2, 8, -2, 1, -3, 2, 7, -1), // FamiliarBlows
      draw("blocking", "crafting", FIRST, 1, -4, 6, -2, -4, 3, 2, -3), // RivetedGuard
      draw("blocking", "crafting", SECOND, 1, 11, 5, 0, -1, 3, -2, -3), // ArrowCatcher
      draw("blocking", "crafting", THIRD, 2, 4, -5, -3, -1, 1, 4, 5), // ChainFitter
      draw("blocking", "discovery", FIRST, 2, -8, 4, 3, 5, 2, 5, 1), // KnownFoe
      draw("blocking", "enchanting", SECOND, 1, 7, 7, -4, 0, 1, 2, 5), // UnbreakingTemper
      draw("blocking", "herbalism", SECOND, 3, -5, -7, 1, 1, 2, 0, 7), // SapMending
      draw("blocking", "hunter", FIRST, 1, 4, -8, -3, 6, 2, -2, 8), // GuardedInstinct
      draw("blocking", "pickaxe", FIRST, 2, 6, -6, -3, -6, 1, -2, 4), // CobblePatch
      draw("blocking", "seaborne", THIRD, 1, -6, 6, 3, 3, 3, 5, -8), // DrenchedShield
      draw("blocking", "taming", THIRD, 1, -5, 5, 2, -3, 1, 8, 6), // PackCounter
      draw("blocking", "tragoul", SECOND, 2, 5, -7, 4, 6, 3, -4, 7), // MarrowRim
      draw("blocking", "unarmed", SECOND, 1, -8, 0, 8, 3, 1, 3, -3), // BashCombo
      draw("blocking", "unarmed", THIRD, 3, 6, 1, -5, -2, 1, 11, 2), // PressureCounter

      draw("brewing", "agility", FIRST, 1, -8, 5, -3, -5, 1, 11, 0), // FleetfootDraught
      draw("brewing", "discovery", FIRST, 2, 1, -7, -4, 6, 3, 8, 5), // SeersDraught
      draw("brewing", "hunter", FIRST, 2, -6, -5, 6, 1, 3, -2, 8), // ScentBrew
      draw("brewing", "pickaxe", FIRST, 2, 6, 7, -5, -6, 1, 3, -5), // ProspectorsDraught
      draw("brewing", "ranged", THIRD, 1, 10, -6, 0, -1, 2, -8, 7), // TippedRecovery
      draw("brewing", "rift", THIRD, 3, -8, 1, 2, -4, 1, -2, 2), // SteadyRift
      draw("brewing", "seaborne", SECOND, 3, 3, -9, -4, 2, 2, 3, 8), // KelpTincture
      draw("brewing", "stealth", FIRST, 2, 0, -6, 3, 3, 3, -10, 5), // VeilCloud

      draw("chronos", "axes", SECOND, 1, -9, -3, 6, 7, 3, -5, -1), // EchoThrow
      draw("chronos", "crafting", FIRST, 1, 8, 7, -6, -5, 3, 8, 7), // UnwornEdge
      draw("chronos", "crafting", SECOND, 3, -3, 5, 1, -2, 1, 8, -6), // PocketHours
      draw("chronos", "discovery", FIRST, 2, -8, 1, 7, 4, 3, -7, 1), // RememberedFoe
      draw("chronos", "excavation", FIRST, 1, -6, -4, 8, 4, 3, 0, 1), // EchoClod
      draw("chronos", "excavation", SECOND, 1, 6, 4, -7, -7, 2, 5, 4), // RewoundEarth
      draw("chronos", "hunter", SECOND, 1, -7, 4, 3, -7, 3, 5, -7), // RootedPrey
      draw("chronos", "hunter", THIRD, 3, 8, -3, 4, -2, 1, -7, 7), // OvertimeInstinct
      draw("chronos", "nether", THIRD, 1, 2, -8, 5, 5, 3, 1, 9), // LongEmber
      draw("chronos", "pickaxe", SECOND, 1, 9, 8, -2, 0, 3, -3, -1), // StilledFlow
      draw("chronos", "pickaxe", THIRD, 3, -3, -6, 3, 1, 1, -1, 8), // OreFurnace
      draw("chronos", "seaborne", SECOND, 3, -9, -4, -3, 0, 1, 9, 6), // TideAccelerate
      draw("chronos", "tragoul", SECOND, 1, 3, 9, 1, 0, 3, 0, -1), // FrozenTithe

      draw("crafting", "architect", SECOND, 2, -8, -5, 2, 5, 2, 10, -5), // TemplateCopy
      draw("crafting", "architect", THIRD, 3, -10, 3, 2, 2, 1, 6, -2), // FineChalk
      draw("crafting", "axes", SECOND, 1, -5, 8, 4, -4, 2, 9, -1), // TimberMasterwork
      draw("crafting", "blocking", FIRST, 1, -4, 7, -4, -4, 2, 5, -2), // TunedShield
      draw("crafting", "brewing", FIRST, 2, 2, 8, -2, -5, 2, -8, -1), // BrewedRations
      draw("crafting", "brewing", SECOND, 1, -9, 6, 0, -1, 3, 8, 6), // PotionSplice
      draw("crafting", "brewing", THIRD, 3, -2, 8, -4, -6, 2, 6, -4), // SteepedLining
      draw("crafting", "discovery", FIRST, 1, -5, -3, 9, 7, 2, 6, 4), // ChartedCompass
      draw("crafting", "discovery", SECOND, 2, -7, 5, -4, -5, 2, 6, -5), // SherdMold
      draw("crafting", "enchanting", FIRST, 1, 0, 8, -5, -5, 3, 9, -4), // EtchedReforge
      draw("crafting", "enchanting", THIRD, 1, 7, 6, -2, -4, 1, 3, -1), // MasterworkDiscount
      draw("crafting", "excavation", FIRST, 1, -7, 3, 7, 1, 1, -6, -3), // SiftersGrid
      draw("crafting", "excavation", THIRD, 2, -6, 7, 2, -7, 1, 10, -2), // MasterworkSpade
      draw("crafting", "golemancy", FIRST, 3, -7, 0, 4, 5, 1, 1, -5), // BenchRunes
      draw("crafting", "golemancy", SECOND, 2, -5, -8, -5, 3, 2, 6, 7), // WorkshopGolems
      draw("crafting", "herbalism", FIRST, 2, -7, -5, 3, -3, 3, 6, 8), // GardenersMasterwork
      draw("crafting", "herbalism", THIRD, 1, 7, 7, 4, -4, 1, -7, -6), // SeedSatchel
      draw("crafting", "hunter", FIRST, 1, 3, 9, 0, -7, 2, -6, 3), // TrophyForging
      draw("crafting", "hunter", SECOND, 3, 7, -6, -4, -2, 1, 8, 7), // SnareKit
      draw("crafting", "kinetics", THIRD, 1, 0, 9, 3, -8, 3, 2, -9), // BallastPacks
      draw("crafting", "nether", FIRST, 1, 6, 8, 0, -6, 1, -5, 6), // HellforgedSmithing
      draw("crafting", "rift", FIRST, 1, -10, -2, 8, 4, 2, 2, -4), // EnderWorkbench
      draw("crafting", "rift", THIRD, 2, 7, -7, -4, 1, 2, 5, 8), // VoidStitchedArmor
      draw("crafting", "seaborne", FIRST, 1, -2, -7, 5, 8, 1, 0, 3), // TridentPattern
      draw("crafting", "stealth", FIRST, 3, -8, 3, 1, -5, 3, 7, -2), // FeltLining
      draw("crafting", "stealth", SECOND, 2, -6, -4, -1, -6, 3, 8, -4), // SoftSoles
      draw("crafting", "stealth", THIRD, 2, -7, 7, 1, 9, 1, 6, -6), // SkullMask
      draw("crafting", "tragoul", FIRST, 2, 1, 8, -3, -7, 1, 5, -4), // BloodSetCraft
      draw("crafting", "unarmed", FIRST, 1, 8, 5, -8, 0, 2, 6, -4), // HandWraps
      draw("crafting", "unarmed", SECOND, 1, -9, -4, 6, 2, 1, -4, 6), // StitchedCombo

      draw("discovery", "excavation", THIRD, 2, -6, -7, -5, 3, 1, 6, 2), // EarthenArmor
      draw("discovery", "nether", SECOND, 1, 4, -8, 4, 6, 3, -2, 6), // BasaltArmor
      draw("discovery", "pickaxe", THIRD, 2, -8, 2, 2, -4, 3, 3, -6), // StoneBound
      draw("discovery", "swords", THIRD, 2, -5, 5, 4, -7, 1, -7, -6), // GroundTruth
      draw("discovery", "tragoul", THIRD, 3, -4, -7, 2, 8, 1, 8, 4), // PilgrimsServant
      draw("discovery", "unarmed", FIRST, 1, 6, -7, -8, 0, 1, -6, 4), // StoneKnuckles

      draw("enchanting", "axes", SECOND, 1, -8, 6, 3, -5, 2, -5, 8), // TimberReroll
      draw("enchanting", "excavation", THIRD, 1, 0, 9, -4, -6, 2, 6, 3), // EarthenReroll
      draw("enchanting", "hunter", SECOND, 2, 8, 5, -2, -4, 2, 2, 9), // TrophyReroll
      draw("enchanting", "nether", SECOND, 1, -3, -7, 6, 5, 3, 4, 2), // FireproofBond
      draw("enchanting", "swords", SECOND, 3, -7, 2, 6, 0, 1, 1, -6), // HeirloomInk

      draw("excavation", "agility", SECOND, 1, -8, -5, 1, 5, 1, 10, -4), // DiggingStride
      draw("excavation", "axes", FIRST, 2, 4, 8, -3, -7, 1, -8, -4), // RootSpade
      draw("excavation", "brewing", SECOND, 2, 0, 8, 5, 1, 3, 1, -9), // BrewedSpelunker
      draw("excavation", "brewing", THIRD, 1, 7, 3, -7, -2, 1, 5, -5), // LuckySieve
      draw("excavation", "crafting", SECOND, 2, -9, -4, 4, 6, 1, 0, -3), // MasterworkMerge
      draw("excavation", "discovery", FIRST, 2, -7, 4, 1, -5, 1, 8, -7), // DigSite
      draw("excavation", "discovery", SECOND, 3, -8, -6, 2, -3, 1, 4, 8), // FossilFind
      draw("excavation", "discovery", THIRD, 1, -6, 7, 0, -5, 2, 10, -6), // SurveyBurrow
      draw("excavation", "golemancy", FIRST, 2, 7, 3, 5, -5, 1, -10, -4), // SpoilCart
      draw("excavation", "herbalism", SECOND, 1, -6, 6, 6, 1, 2, -4, -6), // SiftedSeeds
      draw("excavation", "herbalism", THIRD, 1, 2, 7, -2, -6, 3, 4, 4), // MudPlanter
      draw("excavation", "kinetics", SECOND, 1, 5, 9, 0, -10, 1, -11, -3), // TitanDigger
      draw("excavation", "nether", THIRD, 1, -5, 6, -2, -5, 3, 6, 2), // AshenLanding
      draw("excavation", "pickaxe", SECOND, 1, 1, 9, -1, -8, 3, 7, 3), // DeepPing
      draw("excavation", "pickaxe", THIRD, 1, -3, 8, 2, -7, 1, 0, -11), // DeepBurrow
      draw("excavation", "stealth", FIRST, 1, 8, 5, -1, -7, 2, -7, -7), // ShaftFoxhole
      draw("excavation", "stealth", SECOND, 3, -3, 4, 3, -4, 2, 5, -3), // QuietDigging
      draw("excavation", "taming", THIRD, 2, 6, 5, 3, -5, 3, -6, -4), // SoftLandingPack
      draw("excavation", "tragoul", THIRD, 1, -7, -3, 4, -5, 2, 6, 6), // BoneDirt
      draw("excavation", "unarmed", FIRST, 1, -7, 0, 5, -6, 1, -4, -7), // MoleHands
      draw("excavation", "unarmed", SECOND, 1, 6, -8, -6, 3, 1, 7, 5), // ClodCombo

      draw("golemancy", "architect", SECOND, 2, 6, 7, -1, -8, 1, -10, 1), // DemolitionGolem
      draw("golemancy", "brewing", FIRST, 2, 1, 7, -3, -3, 2, 5, 5), // AlchemistGolem
      draw("golemancy", "chronos", FIRST, 3, -6, 1, -1, 4, 3, 4, 2), // TickKeeper
      draw("golemancy", "chronos", SECOND, 3, 6, 8, 2, -5, 3, 2, -6), // DormantHours
      draw("golemancy", "crafting", FIRST, 2, -7, 5, 5, 4, 1, 4, -4), // BenchGolem
      draw("golemancy", "crafting", THIRD, 1, 8, 2, -2, -6, 2, 3, 2), // TinkeredRepairs
      draw("golemancy", "discovery", FIRST, 2, -8, -3, -4, 6, 1, 8, 8), // ScoutGolem
      draw("golemancy", "discovery", SECOND, 1, 2, 8, 5, -7, 3, -8, -5), // DigSiteGolem
      draw("golemancy", "excavation", FIRST, 2, 7, 9, -1, -6, 1, 3, -8), // DiggerGolem
      draw("golemancy", "herbalism", FIRST, 2, -6, -6, 3, -4, 2, -1, 7), // GreenHands
      draw("golemancy", "herbalism", SECOND, 3, -10, 0, 2, 4, 1, 8, -5), // SowingGolems
      draw("golemancy", "nether", FIRST, 2, 7, 0, -8, 3, 2, 3, -4), // GolemBarterer
      draw("golemancy", "pickaxe", FIRST, 1, -3, 9, -1, -5, 2, 6, -3), // MinersCore
      draw("golemancy", "pickaxe", SECOND, 3, -10, 1, 0, 7, 2, 9, 0), // GolemSurvey
      draw("golemancy", "seaborne", FIRST, 3, 7, -8, 0, 5, 1, -6, 8), // FortuneAnglers
      draw("golemancy", "seaborne", THIRD, 2, -7, -4, -1, 4, 3, 6, 2), // BrineGolems

      draw("herbalism", "architect", THIRD, 1, -6, 2, -3, -6, 2, 5, -6), // PlanterBoxes
      draw("herbalism", "brewing", SECOND, 1, 9, 1, -3, -6, 2, -8, 0), // WildPantry
      draw("herbalism", "chronos", FIRST, 1, -9, -6, -1, 7, 2, 8, 4), // HeadStart
      draw("herbalism", "discovery", FIRST, 3, -4, -8, 2, 3, 2, -6, 7), // HeirloomCrops
      draw("herbalism", "discovery", SECOND, 3, -9, 2, 0, 5, 1, 10, -3), // FieldSurvey
      draw("herbalism", "enchanting", THIRD, 2, 1, 9, -6, 1, 3, 4, -6), // BluePetals
      draw("herbalism", "excavation", FIRST, 2, 8, 3, 0, -6, 1, -8, -3), // RootHunter
      draw("herbalism", "kinetics", THIRD, 1, -11, -4, 3, -5, 2, 7, 5), // SkatingBloom
      draw("herbalism", "rift", THIRD, 3, 3, -8, -6, 4, 1, 4, 7), // ChorusLuck
      draw("herbalism", "seaborne", FIRST, 2, 8, 9, -4, 2, 1, -6, -8), // MonsoonFields
      draw("herbalism", "stealth", SECOND, 2, 5, 4, -6, -2, 3, -3, -4), // QuietHarvest

      draw("hunter", "architect", FIRST, 1, 0, -7, 7, 5, 2, -8, 3), // SuddenBlind
      draw("hunter", "architect", THIRD, 2, -7, 0, 6, -5, 3, 2, 0), // HomeGround
      draw("hunter", "blocking", THIRD, 1, 8, -6, -6, 6, 2, 5, -4), // TrailReturn
      draw("hunter", "brewing", THIRD, 2, -2, 9, 0, -6, 2, 4, -4), // BloodedVial
      draw("hunter", "chronos", FIRST, 3, 8, -2, 1, -1, 1, -9, 3), // PatientPredator
      draw("hunter", "chronos", THIRD, 2, -6, 8, 3, -6, 3, -6, 8), // CleanHour
      draw("hunter", "discovery", FIRST, 1, 3, -6, -6, 8, 2, -3, 3), // BigGameCompass
      draw("hunter", "excavation", SECOND, 1, -6, 3, 1, -8, 1, 8, 6), // AmbushShaft
      draw("hunter", "golemancy", SECOND, 2, 9, 3, -2, -5, 1, -5, 4), // GathererSpoils
      draw("hunter", "pickaxe", SECOND, 2, -9, -1, 1, -4, 3, 9, 3), // StoneTrail
      draw("hunter", "pickaxe", THIRD, 1, -3, -5, 4, 7, 3, 6, 6), // HardHide
      draw("hunter", "unarmed", FIRST, 1, 9, -3, -6, -4, 1, 8, 7), // CorneredBrawler

      draw("kinetics", "discovery", SECOND, 1, -8, 3, 7, -2, 1, -5, 1), // PocketBrushing
      draw("kinetics", "rift", SECOND, 2, -7, 6, 0, -5, 3, 6, -2), // SoftPearl
      draw("kinetics", "tragoul", THIRD, 1, 2, -9, -3, 5, 2, 5, 6), // BracedMarrow

      draw("nether", "architect", FIRST, 1, 8, 7, -5, -7, 2, 1, 5), // BrickfiredQuarry
      draw("nether", "axes", SECOND, 1, 7, 6, -3, -4, 1, 0, 8), // EmberLumber
      draw("nether", "brewing", THIRD, 2, 8, 4, 0, -5, 3, -4, 6), // PiglinApothecary
      draw("nether", "crafting", FIRST, 2, -6, -7, -4, 3, 1, 8, 4), // BrickMason
      draw("nether", "crafting", SECOND, 1, 9, 2, -8, 3, 1, 10, 4), // DoubleBarter
      draw("nether", "discovery", FIRST, 2, -7, 3, 6, 6, 2, -5, -3), // BastionBarter
      draw("nether", "discovery", THIRD, 1, 8, -1, 4, 5, 2, -7, 8), // SkullSeek
      draw("nether", "enchanting", THIRD, 1, -7, -2, 6, 2, 3, -2, 9), // BarteredLore
      draw("nether", "hunter", SECOND, 1, 9, -4, -6, 1, 2, 4, 9), // LuckyBarter
      draw("nether", "pickaxe", FIRST, 2, -6, 7, 4, -6, 1, 5, 3), // ForgeHands

      draw("pickaxe", "axes", SECOND, 1, 7, 5, -3, -4, 1, -11, -4), // MineshaftBore
      draw("pickaxe", "chronos", THIRD, 3, -10, 0, 4, 5, 3, 9, 3), // LastingSurvey
      draw("pickaxe", "discovery", FIRST, 2, -7, 6, 1, 2, 1, 8, -7), // SeamSurvey
      draw("pickaxe", "enchanting", THIRD, 1, 6, 1, -4, -7, 2, -1, 8), // VeinExperience
      draw("pickaxe", "herbalism", SECOND, 2, -8, -3, -3, 6, 2, 7, 3), // LushSense
      draw("pickaxe", "seaborne", SECOND, 3, 8, 4, -6, -3, 1, -2, 7), // SalvageScan
      draw("pickaxe", "taming", FIRST, 1, -9, 1, -4, -6, 2, 10, -4), // OreHound
      draw("pickaxe", "tragoul", SECOND, 3, 1, -10, 0, 2, 1, -6, 9), // FossilRaise

      draw("ranged", "chronos", THIRD, 1, 11, 3, 0, -3, 3, -2, -5), // SlowingPin
      draw("ranged", "discovery", FIRST, 1, -9, 0, 6, 8, 3, 8, 0), // ScoutArrow
      draw("ranged", "golemancy", FIRST, 1, -10, 2, 7, 0, 1, 4, 6), // SpotterShot
      draw("ranged", "pickaxe", THIRD, 1, 10, 5, 1, -6, 2, 5, -4), // SightedOre
      draw("ranged", "taming", THIRD, 2, 7, -6, 0, 8, 1, -9, 4), // SpotterParrot

      draw("rift", "agility", THIRD, 1, -3, -9, 4, 0, 1, -2, 10), // VoidKip
      draw("rift", "blocking", SECOND, 2, 8, 5, -6, 1, 1, -3, -5), // ShieldLocker
      draw("rift", "blocking", THIRD, 1, -11, 2, 0, -5, 2, 4, -3), // ArrowHoard
      draw("rift", "brewing", SECOND, 1, 7, -5, -5, 6, 2, 0, -2), // VoidRefill
      draw("rift", "chronos", FIRST, 1, -11, -3, 9, 2, 2, -6, -1), // BlinkWake
      draw("rift", "crafting", FIRST, 2, 9, 5, 0, -1, 1, 1, -3), // VoidCompactor
      draw("rift", "crafting", THIRD, 1, 8, 7, -7, 0, 2, 7, 6), // VoidReturn
      draw("rift", "discovery", THIRD, 2, -10, 6, -4, 0, 1, 2, -4), // RuinMagnet
      draw("rift", "enchanting", THIRD, 1, 8, 0, -7, -4, 2, 4, -5), // VoidGrind
      draw("rift", "herbalism", SECOND, 2, -6, 4, 6, 3, 1, 5, -7), // SeedSupply
      draw("rift", "kinetics", FIRST, 1, -7, 7, -2, -8, 1, 11, -5), // ArrivalShock
      draw("rift", "ranged", FIRST, 2, 6, -8, -5, 4, 1, 9, 7), // QuiverRift
      draw("rift", "ranged", THIRD, 1, -9, 3, 2, -7, 1, 10, 8), // BankedPearl
      draw("rift", "stealth", SECOND, 3, 8, 2, 1, -2, 3, -2, -1), // HushedMagnet
      draw("rift", "tragoul", SECOND, 2, -9, 1, 0, 7, 1, 2, -6), // VoidOssuary
      draw("rift", "unarmed", THIRD, 1, 8, 2, -5, 0, 2, 0, -3), // KnuckleStash

      draw("seaborne", "hunter", SECOND, 1, -5, -6, 7, 5, 3, -6, 7), // InkEscape
      draw("seaborne", "swords", THIRD, 1, 7, 8, 0, 1, 2, -3, -9), // BleedingTrident

      draw("stealth", "architect", FIRST, 2, 3, -6, -5, 6, 3, 8, 4), // SmokeBlind
      draw("stealth", "architect", THIRD, 2, 7, 2, -4, 5, 3, -4, -1), // SafeHouse
      draw("stealth", "axes", THIRD, 2, 4, 6, -4, -4, 3, -6, -4), // QuietWoodcutter
      draw("stealth", "discovery", FIRST, 3, -8, 3, 2, 4, 2, 6, -3), // ShadowSurvey
      draw("stealth", "discovery", THIRD, 3, 6, 2, 1, -6, 2, -7, -5), // StoneGhost
      draw("stealth", "excavation", FIRST, 1, -7, -5, 5, 0, 3, -3, 8), // DustCloud
      draw("stealth", "excavation", THIRD, 2, -8, -2, 1, 0, 3, 7, -2), // SoundingSteps
      draw("stealth", "ranged", THIRD, 3, 8, 4, 2, 5, 1, -9, 3), // HuntersSightLine

      draw("swords", "architect", THIRD, 2, -7, -3, 7, 4, 1, 2, 5), // StonecutterHone
      draw("swords", "enchanting", SECOND, 1, 8, -4, -4, 4, 2, -7, 3), // LapisHone

      draw("taming", "architect", THIRD, 1, 9, 2, -5, -6, 2, -1, 1), // TidyHounds
      draw("taming", "brewing", SECOND, 1, -6, 7, 0, -7, 2, 4, -3), // PainDraught
      draw("taming", "discovery", THIRD, 1, -8, -5, 2, 6, 1, 11, -3), // ScoutMount
      draw("taming", "hunter", SECOND, 1, 11, 6, -9, -3, 2, -1, -5), // LongFetch
      draw("taming", "kinetics", THIRD, 1, 6, -6, -7, 5, 1, 0, 7), // LungingGuard
      draw("taming", "nether", THIRD, 2, -9, 0, 3, -5, 1, 7, 4), // PackHarvest
      draw("taming", "ranged", FIRST, 1, 9, -5, -2, 9, 2, -9, 3), // LlamaArtillery
      draw("taming", "ranged", SECOND, 1, -11, 0, 3, 3, 1, 8, -4), // ArrowHounds
      draw("taming", "rift", SECOND, 1, 9, -4, -10, 6, 3, 1, -4), // VoidFetch

      draw("tragoul", "crafting", FIRST, 1, 8, 6, -8, -3, 2, -6, -7), // ScrapLance
      draw("tragoul", "crafting", THIRD, 2, -5, -7, 4, 2, 1, -1, 9), // SkullRaised
      draw("tragoul", "nether", SECOND, 3, 4, -8, -6, 2, 2, 7, 6), // WitherServants

      draw("unarmed", "axes", THIRD, 1, -10, 0, 0, 1, 1, -4, -5), // ClapShake
      draw("unarmed", "discovery", SECOND, 3, 1, -8, 5, 7, 3, 3, 5), // StillCompass
      draw("unarmed", "herbalism", FIRST, 1, 8, -4, -8, 2, 1, 3, 5), // ThreshersFist
      draw("unarmed", "hunter", THIRD, 1, 10, 4, -6, -1, 1, -3, -4), // SnatchedWeapon
      draw("unarmed", "kinetics", FIRST, 1, -6, 9, 2, -8, 1, 10, -5), // FallingClap
      draw("unarmed", "kinetics", SECOND, 1, -11, -1, 9, 2, 1, 3, 1)); // RunningRam
}
