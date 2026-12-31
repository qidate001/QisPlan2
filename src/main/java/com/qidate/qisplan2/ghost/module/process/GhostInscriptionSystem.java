package com.qidate.qisplan2.ghost.module.process;

import com.qidate.qisplan2.ghost.module.host.block.GhostBlockHosts;
import com.qidate.qisplan2.ghost.module.form.GhostForm;
import com.qidate.qisplan2.QisPlan2;
import com.qidate.qisplan2.ghost.module.form.GhostTextSurface;
import com.qidate.qisplan2.ghost.module.GhostModuleHost;
import com.qidate.qisplan2.ghost.module.GhostModuleContext;
import com.qidate.qisplan2.ghost.module.GhostModuleCombatState;
import com.qidate.qisplan2.ghost.module.GhostModuleRegistry;
import com.qidate.qisplan2.core.ModSounds;
import com.qidate.qisplan2.ghost.curse.Curse;
import com.qidate.qisplan2.ghost.curse.CurseManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.UUID;
import java.util.List;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityActions;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityBehavior;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostAbilityFlow;
import com.qidate.qisplan2.ghost.module.ability.flow.GhostEffectTarget;
import com.qidate.qisplan2.ghost.module.host.GhostEffectTargets;

public final class GhostInscriptionSystem {

    /**
     * 每 0.6 秒播放一次刻字音效。
     */
    public static final int SOUND_INTERVAL = 12;

    private GhostInscriptionSystem() {}

    /** 文字输入提交后建立完整能力会话；刻写占用写字者，离线、换维度或表面失效即取消。 */
    public static void start(MinecraftServer server,ServerPlayer inscriber,GhostTextSurface surface,String inscription) {
        if(!(surface instanceof GhostModuleHost host) || host.getModules().isEmpty())return;
        // 多模块表面必须定位实际提供文字诅咒的模块，不能把保存顺序第一项当来源。
        var moduleId=host.getModules().stream().filter(entry->{
            var definition=GhostModuleRegistry.get(entry.id());
            return definition!=null && definition.curses().stream().anyMatch(type->GhostForm.TEXT.equals(type.form().representation()));
        }).map(entry->entry.id()).findFirst().orElse(null);
        if(moduleId==null)return;
        var moduleContext=new GhostModuleContext(host,moduleId);
        var intended=server.getPlayerList().getPlayerByName(inscription);
        var task=new InscriptionTask(inscriber.getUUID(),surface.textPosition(),inscription,
                intended==null?null:intended.getUUID(),calculateInscriptionDuration(surface.text(),inscription));
        var dimension=inscriber.level().dimension();
        var flow=new GhostAbilityFlow<InscriptionTask>(new GhostAbilityBehavior<>() {
            /** 刻写尚未完成时，不允许同一个身体开始其他占用行为。 */
            public boolean occupiesBody(){return true;}
            /** 正常刻至最后一笔；受阻时只重试最后一笔，保持整个会话。 */
            public Step advance(InscriptionTask current,GhostAbilityFlow.Progress progress){
                long now=server.overworld().getGameTime();
                if(now<current.blockedUntil)return Step.RUNNING;
                if(current.ticks<Math.max(0,current.duration()-1)){
                    current.ticks++;
                    if(current.ticks%SOUND_INTERVAL==0)playInscriptionSound(server,inscriber,current);
                    return Step.RUNNING;
                }
                if(current.targetId()!=null){
                    var process=GhostProcesses.dispatch(server,new GhostProcess(current.targetId(),GhostProcess.Stage.INSCRIPTION,
                            GhostForm.TEXT,1,current.inscription()));
                    if(process.blocked()){
                        current.blockedUntil=now+20;
                        surface.text(process.text());
                        return Step.RUNNING;
                    }
                }
                return Step.READY;
            }
            /** 外界干扰维持当前文字；不补交诅咒，也不重新开始刻写计时。 */
            public void interrupted(InscriptionTask current,GhostAbilityFlow.Progress progress){/* 保持当前文字，不重复写入或结算。 */}
        }, current -> {
            var selected=server.getPlayerList().getPlayerByName(current.inscription());
            return selected==null?List.of(GhostAbilityFlow.LOCAL):List.of(GhostEffectTargets.entity(host,moduleId,selected));
        }, (current,target,strength)->{
            finish(server,inscriber,current,target,strength);return true;
        }, current -> host.getModules().stream().filter(entry->entry.id().equals(moduleId)).mapToDouble(entry->entry.intensity()).findFirst().orElse(0));
        GhostAbilityActions.start(server,inscriber,flow,task,
                ()->inscriber.isAlive()&&!inscriber.isRemoved()&&inscriber.level().dimension().equals(dimension)
                    && inscriber.level().hasChunkAt(task.pos())
                    && GhostBlockHosts.blockEntity(inscriber.level(),task.pos())==surface
                    && moduleContext.exists() && moduleContext.progress().allows(host,moduleId)
                    && (moduleContext.world().actionSuppressed() || host.controlsIntrinsicModules() || GhostModuleCombatState.available(moduleContext.getData())),
                ()->moduleContext.exists()&&!moduleContext.world().actionSuppressed(),
                ()->moduleContext.world().actionSuppressed(),success->{},false);
    }

    /**
     * 播放刻字声音。
     *
     * <p>
     * 刻字者与被刻名字的玩家都会听见。
     */
    private static void playInscriptionSound(
            MinecraftServer server,
            ServerPlayer inscriber,
            InscriptionTask task
    ) {

        /*
         * 刻字者听见。
         */
        inscriber.playNotifySound(
                ModSounds.GHOST_TOMBSTONE_INSCRIBE.get(),
                SoundSource.BLOCKS,
                1.0F,
                1.0F
        );

        /*
         * 被刻名字的玩家听见。
         */
        if (task.targetId() != null) {

            ServerPlayer target =
                    server.getPlayerList()
                            .getPlayer(
                                    task.targetId()
                            );

            if (target != null
                    && target != inscriber) {

                target.playNotifySound(
                        ModSounds.GHOST_TOMBSTONE_INSCRIBE.get(),
                        SoundSource.BLOCKS,
                        1.0F,
                        1.0F
                );
            }
        }
    }


    /**
     * 刻字完成。
     */
    private static void finish(
            MinecraftServer server,
            ServerPlayer inscriber,
            InscriptionTask task, GhostEffectTarget resolvedTarget, double strength
    ) {

        if (!(GhostBlockHosts.blockEntity(inscriber.level(), task.pos())
                instanceof GhostTextSurface blockEntity) || (blockEntity instanceof com.qidate.qisplan2.block.entity.ModularGhostBlockEntity host && !host.canInscribe())) {

            return;
        }

        /*
         * ========================================================
         * 先移除墓碑原本产生的诅咒。
         * ========================================================
         */
        CurseManager.removeBySource(server,curse->curse.getSource().matchesAnchor(blockEntity.textDimension(),blockEntity.textPosition()));

        /*
         * ========================================================
         * 保存新的刻字。
         *
         * 即使新铭文为空，也允许正常保存。
         * ========================================================
         */
        blockEntity.text(
                task.inscription()
        );

        /*
         * ========================================================
         * 如果最终铭文为空，
         * 那么前面的旧诅咒已经移除，
         * 此次刻字到此结束。
         * ========================================================
         */
        if (task.inscription().isEmpty()) {

            QisPlan2.LOGGER.info(
                    "[鬼墓碑] {} 完成擦除：墓碑铭文已清空",
                    inscriber.getGameProfile().getName()
            );

            return;
        }

        /*
         * ========================================================
         * 查找新的目标。
         * ========================================================
         */
        if(!(resolvedTarget.identity() instanceof UUID targetId))return;

        if(!(blockEntity instanceof GhostModuleHost host))return;
        Curse curse=null;
        for(var entry:host.getModules()){
            var module=GhostModuleRegistry.get(entry.id());if(module==null)continue;
            for(var type:module.curses()){
                if(!type.form().representation().equals(GhostForm.TEXT))continue;
                var initialState=new CompoundTag();initialState.putInt("Strength",(int)Math.max(1,strength));
                curse=type.createAt(targetId,blockEntity.textDimension(),blockEntity.textPosition(),initialState);
                if(curse!=null)break;
            }
            if(curse!=null)break;
        }
        if(curse==null)return;

        resolvedTarget.addCurse(curse);

        QisPlan2.LOGGER.info(
                "[鬼墓碑] {} 完成刻字：{}",
                inscriber.getGameProfile().getName(),
                task.inscription()
        );
    }


    /**
     * 计算一次刻字操作需要的时间。
     *
     * <p>
     * 使用最长公共子序列（LCS）寻找旧铭文与新铭文
     * 中可以保留的部分。
     *
     * <p>
     * 不在公共子序列中的旧字符视为需要擦除，
     * 不在公共子序列中的新字符视为需要刻写。
     */
    private static int calculateInscriptionDuration(
            String oldText,
            String newText
    ) {

        int[] oldCodePoints =
                oldText.codePoints().toArray();

        int[] newCodePoints =
                newText.codePoints().toArray();

        int oldLength =
                oldCodePoints.length;

        int newLength =
                newCodePoints.length;

        /*
         * dp[i][j]：
         *
         * oldText 前 i 个字符
         * 与
         * newText 前 j 个字符
         *
         * 所需要的最小操作时间。
         */
        int[][] dp =
                new int[
                        oldLength + 1
                        ][
                        newLength + 1
                        ];

        /*
         * ========================================================
         * 初始化：
         *
         * 从空字符串变成目标字符串，
         * 只能进行刻写。
         * ========================================================
         */
        for (int j = 1; j <= newLength; j++) {

            dp[0][j] =
                    dp[0][j - 1]
                            + getInscriptionTicks(
                            newCodePoints[j - 1]
                    );
        }

        /*
         * ========================================================
         * 初始化：
         *
         * 从旧字符串变成空字符串，
         * 只能进行擦除。
         * ========================================================
         */
        for (int i = 1; i <= oldLength; i++) {

            dp[i][0] =
                    dp[i - 1][0]
                            + getEraseTicks(
                            oldCodePoints[i - 1]
                    );
        }

        /*
         * ========================================================
         * 动态规划。
         * ========================================================
         */
        for (int i = 1; i <= oldLength; i++) {

            for (int j = 1; j <= newLength; j++) {

                int oldCodePoint =
                        oldCodePoints[i - 1];

                int newCodePoint =
                        newCodePoints[j - 1];

                /*
                 * 两个字符相同。
                 *
                 * 直接保留，不需要任何时间。
                 */
                if (oldCodePoint == newCodePoint) {

                    dp[i][j] =
                            dp[i - 1][j - 1];

                    continue;
                }

                /*
                 * 删除旧字符。
                 */
                int eraseCost =
                        dp[i - 1][j]
                                + getEraseTicks(
                                oldCodePoint
                        );

                /*
                 * 新增新字符。
                 */
                int inscriptionCost =
                        dp[i][j - 1]
                                + getInscriptionTicks(
                                newCodePoint
                        );

                /*
                 * 当前选择耗时更少的方案。
                 */
                dp[i][j] =
                        Math.min(
                                eraseCost,
                                inscriptionCost
                        );
            }
        }

        return dp[oldLength][newLength];
    }


    /**
     * 获取刻写一个新字符需要的时间。
     */
    private static int getInscriptionTicks(
            int codePoint
    ) {

        /*
         * 空白不需要刻写时间。
         */
        if (Character.isWhitespace(codePoint)) {
            return 0;
        }

        Character.UnicodeScript script =
                Character.UnicodeScript.of(codePoint);

        /*
         * 中文。
         */
        if (script == Character.UnicodeScript.HAN) {
            return 120;
        }

        /*
         * 日文平假名 / 片假名。
         */
        if (script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA) {
            return 60;
        }

        /*
         * 英文字母。
         */
        if (script == Character.UnicodeScript.LATIN
                && Character.isLetter(codePoint)) {
            return 30;
        }

        /*
         * 下划线、标点、数字等。
         */
        return 10;
    }


    /**
     * 获取擦除一个已有字符需要的时间。
     */
    private static int getEraseTicks(
            int codePoint
    ) {

        /*
         * 空白不需要擦除时间。
         */
        if (Character.isWhitespace(codePoint)) {
            return 0;
        }

        Character.UnicodeScript script =
                Character.UnicodeScript.of(codePoint);

        /*
         * 中文。
         */
        if (script == Character.UnicodeScript.HAN) {
            return 8;
        }

        /*
         * 日文。
         */
        if (script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA) {
            return 5;
        }

        /*
         * 英文。
         */
        if (script == Character.UnicodeScript.LATIN
                && Character.isLetter(codePoint)) {
            return 3;
        }

        /*
         * 下划线、标点、数字等。
         */
        return 1;
    }


    /**
     * 一次正在进行的刻字任务。
     */
    private static final class InscriptionTask {

        private final UUID inscriber;
        private final BlockPos pos;
        private final String inscription;
        private final UUID targetId;
        private final int duration;

        private int ticks = 0;
        private long blockedUntil;

        private InscriptionTask(
                UUID inscriber,
                BlockPos pos,
                String inscription,
                UUID targetId,
                int duration
        ) {
            this.inscriber = inscriber;
            this.pos = pos;
            this.inscription = inscription;
            this.targetId = targetId;
            this.duration = duration;
        }

        private UUID inscriber() {
            return inscriber;
        }

        private BlockPos pos() {
            return pos;
        }

        private String inscription() {
            return inscription;
        }

        private UUID targetId() {
            return targetId;
        }

        private int duration() {
            return duration;
        }
    }
}