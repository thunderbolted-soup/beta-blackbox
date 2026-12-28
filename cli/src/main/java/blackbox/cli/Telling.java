package blackbox.cli;

import blackbox.core.Event;

import java.util.Locale;
import java.util.Map;

/** Says in words what an event means for one entity. What it does not know stays as it is in events.log. */
final class Telling {
    private static final Map<String, String> SPAWN = Map.ofEntries(Map.entry("natural", "the game spawned it"), Map.entry("spawner", "a mob spawner made it"),
            Map.entry("split", "a slime split"), Map.entry("converted", "lightning turned another mob into it"), Map.entry("hatched", "it hatched from a thrown egg"),
            Map.entry("laid", "a chicken laid it"), Map.entry("loot", "dropped by the dead"), Map.entry("wool", "shorn off"), Map.entry("block_drop", "it fell out of a block"),
            Map.entry("player_item", "the player used an item"), Map.entry("thrown", "thrown"), Map.entry("shot", "shot"), Map.entry("dispenser", "a dispenser threw it"),
            Map.entry("fell", "a block began to fall"), Map.entry("lit", "somebody lit it"), Map.entry("loaded", "it was saved in a chunk that was loaded"),
            Map.entry("already_here", "it was there before the recording"), Map.entry("nightmare", "it came to the sleeping player"),
            Map.entry("player_died", "the dead player's"), Map.entry("fished", "fished out"), Map.entry("mod", "a mod or a command made it"),
            Map.entry("unknown", "who made it is not known, see the stack"), Map.entry("unseen", "nobody saw how it came"));
    private static final Map<String, String> GONE = Map.ofEntries(Map.entry("died", "its body vanished"), Map.entry("too_far", "the game removed it, too far from the player"),
            Map.entry("bored", "the game removed it, nobody had been near for long"), Map.entry("peaceful", "peaceful difficulty removes monsters"),
            Map.entry("converted", "it became another mob"), Map.entry("exploded", "it exploded"), Map.entry("too_old", "it lay for too long"),
            Map.entry("picked_up", "picked up"), Map.entry("destroyed", "destroyed"), Map.entry("hit", "it hit something"), Map.entry("stuck_too_long", "it was stuck for too long"),
            Map.entry("landed", "it became a block again"), Map.entry("fell_apart", "there was no place for the block"), Map.entry("unloaded", "its chunk was unloaded"),
            Map.entry("mod", "a mod or a command removed it"), Map.entry("unknown", "who removed it is not known, see the stack"));

    private static final Map<String, String> HIDDEN = Map.of("out_of_view", "the camera did not look there", "distance", "too far away for its size", "first_person", "the player looked out of its eyes",
            "no_chunk", "the chunk it was in was not there", "halite", "Halite found the place behind something or too far", "entityculling", "EntityCulling found it behind something",
            "unknown", "who stopped it is not known");

    private Telling() {
    }

    /** Null when there are no words for it. */
    static String tell(Event e, String who) {
        String name = e.category + "." + e.name;
        return e.who.equals(who) ? own(name, e, e.fields) : other(name, e, e.fields, who);
    }

    private static String own(String name, Event e, Map<String, Object> f) {
        String target = s(f, "target"), why = s(f, "why");
        return switch (name) {
            case "entity.spawn" -> "appeared at " + s(f, "at") + ": " + SPAWN.getOrDefault(why, why) + rest(f, "by", "spawner", "light", "mod", "item", "block", "size", "during");
            case "entity.gone" -> "was gone from " + s(f, "at") + " after " + seconds(f.get("lived")) + ": " + GONE.getOrDefault(why, why)
                    + rest(f, "by", "hit", "cause", "dist", "waited", "mod", "item", "block");
            case "entity.stuck" -> "got stuck in " + s(f, "in");
            case "entity.split" -> "split into " + s(f, "into");
            case "entity.converted" -> "was turned into " + s(f, "into");
            case "entity.tamed" -> "became tame";
            case "entity.sits" -> "sat down";
            case "entity.stands" -> "stood up";
            case "entity.angry" -> "got angry" + rest(f, "at");
            case "entity.calm" -> "calmed down";
            case "entity.sheared" -> "was shorn";
            case "entity.regrown" -> "grew its wool again";
            case "entity.color" -> "changed its colour from " + s(f, "was") + " to " + s(f, "now");
            case "entity.saddled" -> "was saddled";
            case "entity.charged" -> "was charged by lightning";
            case "entity.milked" -> "was milked by " + s(f, "by");
            case "ai.target.found", "ai.target.changed" -> switch (why) {
                case "saw" -> "saw " + target + " " + blocks(f, "dist") + " away and went for it";
                case "near" -> "noticed " + target + " " + blocks(f, "dist") + " away and went for it";
                case "hurt_by" -> "turned on " + target + ", who had hurt it";
                case "pack" -> "went for " + target + ", who had hurt a wolf of its pack";
                case "angry" -> "got angry at " + target;
                case "prey" -> "began to hunt " + target;
                case "for_owner" -> "went for " + target + " for its owner";
                case "already" -> "was already after " + target;
                default -> "went for " + target + ", why: " + why;
            } + (f.containsKey("was") ? ", before that it was after " + s(f, "was") : "");
            case "ai.target.lost" -> "let go of " + s(f, "was") + ": " + why;
            case "ai.sight" -> Boolean.TRUE.equals(f.get("sees")) ? "could see " + target + " " + blocks(f, "dist") + " away"
                    : "could not see " + target + " " + blocks(f, "dist") + " away: " + s(f, "by") + " in between";
            case "ai.path.found" -> ("wander".equals(why) ? "wandered off to " + target : "found a way to " + target) + way(f);
            case "ai.path.partial" -> ("wander".equals(why) ? "wandered off towards " + target : "found no way to " + target) + ", only to " + blocks(f, "short") + " from it" + way(f);
            case "ai.path.none" -> "found no way at all to " + target;
            case "ai.path.node" -> "walked to " + s(f, "node") + " on " + s(f, "path");
            case "ai.path.done" -> "came to the end of " + s(f, "path") + " at " + s(f, "node");
            case "ai.path.dropped" -> (why.equals("gave_up") ? "forgot where it was going" : "left its way, why: " + why) + ", " + s(f, "path") + " had " + s(f, "left") + " nodes left";
            case "ai.path.visited" -> "looked at " + s(f, "count") + " nodes for a way";
            case "ai.attack" -> (Boolean.TRUE.equals(f.get("landed")) ? "hit " : "struck in vain at ") + target + " from " + blocks(f, "dist");
            case "ai.shoot" -> "shot " + s(f, "with") + (f.containsKey("target") ? " at " + target + " " + blocks(f, "dist") + " away" : "");
            case "ai.leap" -> "leaped at " + target + " from " + blocks(f, "dist");
            case "ai.fuse.start" -> "began to hiss at " + target + " from " + blocks(f, "dist");
            case "ai.fuse.stop" -> "stopped hissing at " + target + ": " + why;
            case "damage.hit" -> "was hurt: " + s(f, "cause") + rest(f, "by", "projectile") + ", lost " + s(f, "dealt") + ", " + s(f, "hp") + " left";
            case "damage.rejected" -> "was not hurt: " + s(f, "cause") + rest(f, "by") + ", " + why;
            case "damage.heal" -> "was healed to " + s(f, "hp");
            case "damage.death" -> "died: " + s(f, "cause") + rest(f, "by");
            case "move.knockback" -> "was knocked back by " + s(f, "by");
            case "move.push" -> "was pushed by " + s(f, "by") + (f.containsKey("times") ? ", " + s(f, "times") + " times so far" : "");
            case "render.hidden" -> "was not drawn any more: " + HIDDEN.getOrDefault(s(f, "by"), s(f, "by")) + ", " + blocks(f, "dist") + " away";
            case "render.shown" -> "was drawn again after " + seconds(f.get("ticks"));
            case "move.land" -> "landed on " + s(f, "on") + " after " + blocks(f, "fall") + " of falling";
            case "world.explosion" -> "exploded with power " + s(f, "power") + ", " + s(f, "blocks") + " blocks broke";
            default -> null;
        };
    }

    private static String other(String name, Event e, Map<String, Object> f, String who) {
        boolean by = who.equals(f.get("by"));
        return switch (name) {
            case "entity.spawn" -> e.who + (f.containsKey("item") ? " (" + s(f, "item") + ")" : "") + " came of it: " + s(f, "why");
            case "damage.hit" -> by || who.equals(f.get("projectile")) ? e.who + " lost " + s(f, "dealt") + " to it, " + s(f, "hp") + " left" : null;
            case "damage.death" -> by ? e.who + " died of it" : null;
            case "move.knockback" -> by ? e.who + " was knocked back by it" : null;
            case "move.push" -> by ? e.who + " was pushed by it" : null;
            case "ai.target.found", "ai.target.changed" -> who.equals(f.get("target")) ? e.who + " went for it" : null;
            case "ai.target.lost" -> e.who + " let go of it: " + s(f, "why");
            case "ai.attack" -> who.equals(f.get("target")) ? e.who + (Boolean.TRUE.equals(f.get("landed")) ? " hit it" : " struck at it in vain") : null;
            case "input.click" -> e.who + (Long.valueOf(0).equals(f.get("button")) ? " hit it with " : " used on it ") + s(f, "hand");
            default -> null;
        };
    }

    /** Lines that only differ in where and how much are told once, with how many there were. Null: always apart. */
    static String sameAs(Event e, String who) {
        if (!e.who.equals(who)) return e.name.equals("rejected") ? "other " + e.who + e.fields.get("cause") : null;
        return switch (e.category + "." + e.name) {
            case "ai.path.node" -> "node " + e.fields.get("path");
            case "damage.rejected" -> "rejected";
            default -> null;
        };
    }

    private static String s(Map<String, Object> f, String key) {
        Object v = f.get(key);
        return v == null ? "?" : v instanceof Double d ? String.format(Locale.ROOT, "%.1f", d) : v.toString();
    }

    private static String blocks(Map<String, Object> f, String key) {
        return s(f, key) + " blocks";
    }

    private static String seconds(Object ticks) {
        return ticks instanceof Long t ? String.format(Locale.ROOT, "%.1f s", t / 20.0) : "?";
    }

    /** Those of the fields that are there and say something. */
    private static String rest(Map<String, Object> f, String... keys) {
        StringBuilder all = new StringBuilder();
        for (String key : keys) if (f.containsKey(key) && !"none".equals(f.get(key))) all.append(all.isEmpty() ? " (" : ", ").append(key).append(' ').append(s(f, key));
        return all.isEmpty() ? "" : all.append(')').toString();
    }

    private static String way(Map<String, Object> f) {
        String nodes = s(f, "nodes");
        return ": " + s(f, "path") + ", " + s(f, "len") + " nodes " + (nodes.length() <= 60 ? nodes : nodes.substring(0, nodes.indexOf(')') + 1) + ".." + nodes.substring(nodes.lastIndexOf('(')))
                + (f.containsKey("instead") ? ", instead of " + s(f, "instead") : "");
    }
}
