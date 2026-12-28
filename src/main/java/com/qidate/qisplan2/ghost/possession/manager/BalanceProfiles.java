package com.qidate.qisplan2.ghost.possession.manager;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/** 玩家长期保存的配平方案。只保存布局和分配意图，施放与恢复状态始终跟随厉鬼。 */
public record BalanceProfiles(int active, List<Slot> slots) {
    public static final int MAX = 26, NAME_LIMIT = 24;
    public enum Action { EDIT, SELECT, RENAME, ADD, COPY, DELETE }

    public static boolean validName(String name) {
        return name.length() <= NAME_LIMIT && name.codePoints().noneMatch(c -> c < 32 || c == 127 || c == 167);
    }

    public record Slot(String name, BalancePlan plan) {
        public Slot {
            name = name.strip();
            if (!validName(name))
                throw new IllegalArgumentException("Invalid profile name");
        }
        static final Codec<Slot> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.string(0, NAME_LIMIT).fieldOf("name").forGetter(Slot::name),
                BalancePlan.CODEC.fieldOf("plan").forGetter(Slot::plan)).apply(i, Slot::new));
    }
    private static final Slot BLANK = new Slot("", BalancePlan.EMPTY);
    public static final BalanceProfiles DEFAULT = migrate(BalancePlan.EMPTY);

    public BalanceProfiles {
        slots = List.copyOf(slots);
        if (slots.size() > MAX || active < 0 || active >= slots.size())
            throw new IllegalArgumentException("Invalid profiles");
    }

    public Slot current() { return slots.get(active); }

    /** 旧版单方案及更早的槽位存档均由 BalancePlan 读取，放到 A。空名由各客户端翻译。 */
    private static BalanceProfiles migrate(BalancePlan plan) {
        return new BalanceProfiles(0, List.of(new Slot("", plan), BLANK, BLANK));
    }

    /** 只用当前驾驭的部分覆盖本次编辑，暂离的卡片和关联分配留待重新驾驭。 */
    public BalanceProfiles edit(BalancePlan visible) {
        var old = current().plan();
        var owned = visible.cards().keySet();
        if (!owned.containsAll(old.cards().keySet())) {
            var cards = new java.util.LinkedHashMap<>(old.cards());
            cards.putAll(visible.cards());
            var links = new ArrayList<BalancePlan.Link>();
            var edits = visible.links().iterator();
            for (var l : old.links()) {
                if (!owned.contains(l.source()) || !owned.contains(l.target())) links.add(l);
                else if (edits.hasNext()) links.add(edits.next());
            }
            edits.forEachRemaining(links::add);
            if (cards.size() > 512 || links.size() > BalancePlan.MAX_LINKS) return this;
            visible = new BalancePlan(cards, links);
        }
        var copy = new ArrayList<>(slots);
        copy.set(active, new Slot(current().name(), visible));
        return new BalanceProfiles(active, copy);
    }

    /** 管理操作只指向当前方案，不接受客户端上传的其他方案。 */
    public BalanceProfiles manage(Action action, int index, String name) {
        var copy = new ArrayList<>(slots);
        int next = active;
        switch (action) {
            case SELECT -> {
                if (index < 0 || index >= slots.size()) return this;
                next = index;
            }
            case RENAME -> copy.set(active, new Slot(name, current().plan()));
            case ADD, COPY -> {
                if (slots.size() >= MAX) return this;
                next = slots.size();
                copy.add(action == Action.ADD ? BLANK : new Slot("", current().plan()));
            }
            case DELETE -> {
                if (slots.size() == 1) return this;
                copy.remove(active);
                next = Math.min(active, copy.size() - 1);
            }
            case EDIT -> throw new IllegalArgumentException("Use edit for plan changes");
        }
        return new BalanceProfiles(next, copy);
    }

    private static final Codec<BalanceProfiles> FORMAT = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, MAX - 1).fieldOf("active").forGetter(BalanceProfiles::active),
            Slot.CODEC.listOf(1, MAX).fieldOf("profiles").forGetter(BalanceProfiles::slots)
    ).apply(i, BalanceProfiles::new));
    public static final Codec<BalanceProfiles> CODEC = Codec.either(FORMAT, BalancePlan.CODEC)
            .xmap(e -> e.map(p -> p, BalanceProfiles::migrate), Either::left);

    /** 仅同步目录和生效方案。其他方案的完整数据留在服务端，切换时再送达。 */
    public static final StreamCodec<RegistryFriendlyByteBuf, BalanceProfiles> STREAM_CODEC = StreamCodec.of((buf, p) -> {
        buf.writeVarInt(p.active);
        buf.writeVarInt(p.slots.size());
        for (var slot : p.slots) buf.writeUtf(slot.name(), NAME_LIMIT);
        BalancePlan.STREAM_CODEC.encode(buf, p.current().plan());
    }, buf -> {
        int active = buf.readVarInt(), count = buf.readVarInt();
        if (active < 0 || active >= count || count > MAX) throw new IllegalArgumentException("Invalid profiles");
        var slots = new ArrayList<Slot>(count);
        for (int i = 0; i < count; i++) slots.add(new Slot(buf.readUtf(NAME_LIMIT), BalancePlan.EMPTY));
        slots.set(active, new Slot(slots.get(active).name(), BalancePlan.STREAM_CODEC.decode(buf)));
        return new BalanceProfiles(active, slots);
    });
}
