package app.stigler.core.demo

import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class DemoTest {

    private val all = DemoLibrary.all

    @Test
    fun carregaOs33Exercicios() {
        assertEquals(33, all.size)
        for (ex in all.values) {
            assertEquals(ex, all[ex.id])
            assertTrue(ex.poses.size >= 2, ex.id)
            assertTrue(ex.tips.size >= 3 && ex.avoid.isNotBlank() && ex.muscle.isNotBlank(), ex.id)
            assertTrue(ex.highlights.isNotEmpty() && ex.keys.isNotEmpty(), ex.id)
        }
        assertEquals(6, all.values.count { it.view == DemoView.FRONT })
        assertEquals(listOf("afundo_para_tras_halteres", "dead_bug"), all.values.filter { it.poses.size > 2 }.map { it.id })
    }

    @Test
    fun todaFaseApontaParaPoseExistente() {
        for (ex in all.values) {
            assertTrue(ex.phases.isNotEmpty(), ex.id)
            for (phase in ex.phases) {
                assertTrue(phase.from in ex.poses.indices && phase.to in ex.poses.indices, "${ex.id}: ${phase.label}")
                assertTrue(phase.seconds > 0f, "${ex.id}: ${phase.label}")
            }
            assertEquals(ex.phases.sumOf { it.seconds.toDouble() }.toFloat(), ex.totalSeconds, 1e-4f, ex.id)
        }
    }

    @Test
    fun linhaDoTempoNuncaGeraNaN() {
        for (ex in all.values) {
            val times = listOf(0f, ex.totalSeconds / 2, ex.totalSeconds, ex.totalSeconds * .999f, -1f, ex.totalSeconds * 7.3f)
            for (t in times) {
                val frame = DemoTimeline.at(ex, t)
                assertTrue(frame.phaseIndex in ex.phases.indices, ex.id)
                val joints = DemoSkeleton.of(ex, frame.pose).joints
                assertTrue(joints.all { it.x.isFinite() && it.y.isFinite() }, "${ex.id} em $t s: $joints")
            }
            // O fim do ciclo é o começo do seguinte.
            assertEquals(DemoTimeline.at(ex, 0f), DemoTimeline.at(ex, ex.totalSeconds), ex.id)
            assertEquals(DemoTimeline.pose(ex, ex.phases[0].from), DemoTimeline.at(ex, 0f).pose, ex.id)
            val b = ex.bounds
            assertTrue(b.width > 0 && b.height > 0 && DemoRenderer.aspect(ex).isFinite(), ex.id)
        }
    }

    @Test
    fun alcanceDaCinematicaInversaRespeitado() {
        fun check(root: Vec, joint: Vec, tip: Vec, l1: Float, l2: Float, what: String) {
            assertEquals(l1, (joint - root).length, .01f, what)
            assertEquals(l2, (tip - joint).length, .01f, what)
        }
        for (ex in all.values) {
            var t = 0f
            while (t < ex.totalSeconds) {
                val j = DemoSkeleton.of(ex, DemoTimeline.at(ex, t).pose)
                check(j.armRoot, j.elbow, j.hand, DemoDims.UPPER_ARM, DemoDims.FOREARM, "${ex.id}: braço em $t s")
                check(j.armRoot2, j.elbow2, j.hand2, DemoDims.UPPER_ARM, DemoDims.FOREARM, "${ex.id}: braço 2 em $t s")
                check(j.legRoot, j.knee, j.ankle, DemoDims.THIGH, DemoDims.SHIN, "${ex.id}: perna em $t s")
                check(j.legRoot2, j.knee2, j.ankle2, DemoDims.THIGH, DemoDims.SHIN, "${ex.id}: perna 2 em $t s")
                t += .1f
            }
        }
        // Alvo longe demais: o membro estica até onde dá, na direção do alvo, sem NaN.
        val (joint, tip) = DemoSkeleton.ik(Vec(0f, 0f), Vec(500f, 0f), 42f, 40f, 1)
        assertEquals(81.5f, tip.x, .01f)
        assertEquals(0f, tip.y, .01f)
        assertEquals(42f, joint.length, .01f)
        // Alvo em cima da raiz também não quebra.
        val (j0, t0) = DemoSkeleton.ik(Vec(3f, 3f), Vec(3f, 3f), 58f, 56f, -1)
        assertTrue(listOf(j0.x, j0.y, t0.x, t0.y).all { it.isFinite() })
    }

    @Test
    fun achaADemonstracaoPeloNomeDaFicha() {
        fun id(text: String) = DemoLibrary.find(text)?.id
        assertEquals("supino_halteres_reto", id("supino_halteres_reto"))
        assertEquals("leg_press", id("Leg press"))
        assertEquals("panturrilha_leg_press", id("Panturrilha no leg press"))
        assertEquals("flexao_maos_no_banco", id("Flexão de braço (mãos no banco se precisar)"))
        assertEquals("flexao_pes_elevados", id("Flexão de braço com pés elevados"))
        assertEquals("elevacao_lateral_polia", id("Elevação lateral na polia"))
        assertEquals("mesa_flexora", id("Mesa flexora"))
        assertEquals("rosca_martelo", id("Rosca martelo"))
        assertEquals("triceps_polia", id("Tríceps na polia"))
        assertEquals("remada_maquina", id("Remada na máquina"))
        assertNull(DemoLibrary.find("Exercício que não existe"))
        assertEquals(
            listOf("barra_fixa_elastico", "pullover_halter"),
            DemoLibrary.findAll("Barra fixa com elástico ou pullover com halter").map { it.id },
        )
        assertEquals(listOf("agachamento_goblet", "leg_press"), DemoLibrary.findAll("Agachamento goblet ou leg press").map { it.id })
        // "X ou Y" em find: a primeira parte que casar.
        assertEquals("agachamento_goblet", id("Agachamento goblet ou leg press"))
        assertEquals("leg_press", id("Coisa nenhuma ou leg press"))
        // Id desconhecido cai no nome; id conhecido ganha do nome.
        assertEquals("rosca_martelo", DemoLibrary.find("ex-17", "Rosca martelo")?.id)
        assertEquals("prancha", DemoLibrary.find("prancha", "Rosca martelo")?.id)
        assertEquals(emptyList(), DemoLibrary.findAll("Exercício que não existe"))
    }

    @Test
    fun todoExercicioSeAchaPeloProprioNome() {
        for (ex in all.values) {
            assertEquals(ex.id, DemoLibrary.find(ex.name)?.id, ex.name)
            assertEquals(ex.id, DemoLibrary.find("outro-id", ex.name.uppercase())?.id, ex.name)
        }
    }

    @Test
    fun rotuloDaFaseIgualAoDoPrototipo() {
        val squat = all.getValue("agachamento_goblet")
        assertEquals("desce 1", DemoTimeline.caption(squat, DemoTimeline.at(squat, .2f)))
        assertEquals("desce 3", DemoTimeline.caption(squat, DemoTimeline.at(squat, 2.4f)))
        assertEquals("segura", DemoTimeline.caption(squat, DemoTimeline.at(squat, 2.7f)))
        assertEquals("sobe!", DemoTimeline.caption(squat, DemoTimeline.at(squat, 3.2f)))
        assertEquals("respira", DemoTimeline.caption(squat, DemoTimeline.at(squat, 4.4f)))
        val plank = all.getValue("prancha")
        assertEquals("segura 1 s", DemoTimeline.caption(plank, DemoTimeline.at(plank, .5f)))
        assertEquals("segura 12 s", DemoTimeline.caption(plank, DemoTimeline.at(plank, 11.5f)))
        assertEquals("segura 30 s", DemoTimeline.caption(plank, DemoTimeline.at(plank, 29.9f)))
    }

    @Test
    fun tocadorMarcaORitmoDoAgachamento() {
        val squat = all.getValue("agachamento_goblet")
        val player = DemoPlayer(squat, random = { .5f })
        val beats = mutableListOf<DemoBeat>()
        var steps = 0
        while (player.rep == 1 && steps < 2000) {
            val frame = player.step(1f / 60)
            assertTrue(DemoSkeleton.of(squat, frame.pose).joints.all { it.x.isFinite() && it.y.isFinite() })
            assertTrue(player.look.hairLag.isFinite() && player.look.hairStretch.isFinite() && player.look.glow in 0f..1f)
            beats += player.drainBeats()
            steps++
        }
        assertEquals(2, player.rep)
        // desce (forte + um toque por segundo), segura (nada), sobe (duplo), respira (nada), desce de novo.
        assertEquals(
            listOf(DemoBeat.STRONG_DOWN, DemoBeat.TICK, DemoBeat.TICK, DemoBeat.DOUBLE_UP, DemoBeat.STRONG_DOWN),
            beats,
        )
        assertEquals(emptyList(), player.drainBeats())
    }

    @Test
    fun tocadorComAnimacoesDesligadasFicaParadoEMudo() {
        val squat = all.getValue("agachamento_goblet")
        val player = DemoPlayer(squat, reduced = true)
        val first = player.step(0f)
        repeat(600) { player.step(1f / 60) }
        assertEquals(emptyList(), player.drainBeats())
        assertEquals(0f, player.seconds)
        assertEquals(first.pose, player.frame.pose)
        assertEquals(DemoTimeline.pose(squat, 0), player.frame.pose)
        assertEquals(0f, player.look.hairLag)
        assertEquals(1f, player.look.glow)
    }

    @Test
    fun tocadorArrastaPausaEDaAVolta() {
        val plank = all.getValue("prancha")
        val player = DemoPlayer(plank, random = { 0f })
        val beats = mutableListOf<DemoBeat>()
        repeat(60 * 11) {
            player.step(1f / 60)
            beats += player.drainBeats()
        }
        // Isometria: um aviso no começo e outro a cada 5 s.
        assertEquals(listOf(DemoBeat.HOLD, DemoBeat.HOLD, DemoBeat.HOLD), beats)
        player.scrubTo(.5f)
        assertEquals(false, player.playing)
        assertEquals(.5f * .999f, player.fraction, 1e-3f)
        val paused = player.seconds
        repeat(30) { player.step(1f / 60) }
        assertEquals(paused, player.seconds)
        assertEquals(emptyList(), player.drainBeats())
        player.seconds = -1f
        assertEquals(plank.totalSeconds - 1, player.seconds, 1e-3f)
        player.exercise = all.getValue("rosca_martelo")
        assertEquals(0f, player.seconds)
        assertEquals(1, player.rep)
    }

    @Test
    fun arquivoRuimDizOQueEstaErrado() {
        val text = javaClass.getResourceAsStream("/demo/exercicios.json")!!.readBytes().toString(Charsets.UTF_8)
        fun message(from: String, to: String): String {
            assertTrue(from in text, from)
            return runCatching { DemoLibrary.parse(text.replaceFirst(from, to)) }.exceptionOrNull()?.message.orEmpty()
        }
        assertTrue("vista" in message("\"vista\": \"lado\"", "\"vista\": \"cima\""))
        assertTrue("grupo" in message("\"grupo\": \"perna\"", "\"grupo\": \"asa\""))
        assertTrue("para" in message("\"para\": 1", "\"para\": 9"))
        assertTrue("acende" in message("\"coxa\"", "\"orelha\""))
        assertTrue("formato" in message("stigler.demonstracoes", "outra.coisa"))
        assertEquals(33, DemoLibrary.parse(text).size)
    }

    @Test
    fun umHalterSoValeParaAMaoDeCa() {
        val row = all.getValue("remada_unilateral_halter")
        assertTrue(row.singleDumbbell)
        assertEquals(1, all.values.count { it.singleDumbbell })
        // Campo ausente (arquivo antigo) vale falso.
        val text = javaClass.getResourceAsStream("/demo/exercicios.json")!!.readBytes().toString(Charsets.UTF_8)
        val old = DemoLibrary.parse(text.replace(Regex("\"um_halter\": (true|false),"), ""))
        assertTrue(old.values.none { it.singleDumbbell })
        // Com o campo, a mão de lá fica vazia: some o ferro mais claro do halter de longe.
        fun farIron(ex: DemoExercise): Int {
            val image = AwtDemoCanvas.render(ex, DemoTimeline.pose(ex, 0), oversample = 1)
            var n = 0
            for (y in 0 until image.height) for (x in 0 until image.width) if (near(image.getRGB(x, y) and 0xFFFFFF, 0x5C3A4C, 6)) n++
            return n
        }
        val before = farIron(old.getValue("remada_unilateral_halter"))
        assertTrue(before > 80, "ferro de longe antes: $before; agora: ${farIron(row)}")
        assertTrue(farIron(row) < before / 3, "ferro de longe antes: $before; agora: ${farIron(row)}")
    }

    /**
     * O adaptador do app (Compose) não roda aqui, então o que ele precisa do motor é conferido
     * com um canvas de mentira: `save` e `restore` casados, nada desenhado sem caminho, números
     * finitos, larguras positivas e alfa do brilho entre 0 e 1.
     */
    @Test
    fun desenhoRespeitaOContratoDoCanvas() {
        class Strict : DemoCanvas {
            var depth = 0
            var segments = 0
            var open = false
            var draws = 0
            private fun ok(vararg v: Float) = assertTrue(v.all { it.isFinite() }, "número não finito: ${v.toList()}")
            override fun save() { depth++ }
            override fun restore() { depth--; assertTrue(depth >= 0, "restore sem save") }
            override fun translate(dx: Float, dy: Float) = ok(dx, dy)
            override fun rotate(radians: Float) = ok(radians)
            override fun scale(sx: Float, sy: Float) { ok(sx, sy); assertTrue(sx > 0 && sy > 0, "escala $sx, $sy") }
            override fun beginPath() { segments = 0; open = false }
            override fun moveTo(x: Float, y: Float) { ok(x, y); open = true }
            override fun lineTo(x: Float, y: Float) { ok(x, y); assertTrue(open, "lineTo sem moveTo"); segments++ }
            override fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
                ok(x1, y1, x2, y2, x3, y3); assertTrue(open, "cubicTo sem moveTo"); segments++
            }
            override fun closePath() { assertTrue(open, "closePath sem moveTo"); open = false }
            override fun fill(color: Int) { assertTrue(segments > 0, "fill sem caminho"); draws++ }
            override fun stroke(color: Int, width: Float, roundCap: Boolean) {
                assertTrue(segments > 0, "stroke sem caminho"); assertTrue(width > 0f && width.isFinite()); draws++
            }
            override fun clip() { assertTrue(segments > 0, "clip sem caminho"); assertTrue(depth > 1, "clip fora de save") }
            override fun fillGlow(alpha: Float) { assertTrue(alpha in 0f..1f, "alfa $alpha"); draws++ }
        }
        val looks = listOf(
            DemoLook(), DemoLook(effort = true, time = 1.3f, glow = 0f), DemoLook(blink = true, hairLag = -32f, hairStretch = 30f),
        )
        for (ex in all.values) {
            for (look in looks) {
                for (k in 0..10) {
                    val canvas = Strict()
                    val pose = DemoTimeline.at(ex, ex.totalSeconds * k / 10).pose
                    DemoRenderer.draw(canvas, 240f, 320f, ex, pose, look, floor = k % 2 == 0, margin = 4f, maxScale = 2.3f)
                    assertEquals(0, canvas.depth, "${ex.id}: save e restore descasados")
                    assertTrue(canvas.draws > 30, ex.id)
                }
            }
            // Área sem tamanho: não desenha nem mexe no canvas.
            val empty = Strict()
            DemoRenderer.draw(empty, 0f, 0f, ex, DemoTimeline.pose(ex, 0), DemoLook())
            assertEquals(0, empty.draws + empty.depth, ex.id)
        }
    }

    /**
     * Desenha todas as poses de todos os exercícios em `core/build/demo-shots/`, para conferir de
     * olho contra o protótipo. O que dá para afirmar sem olhar: o Stig aparece (laranja), fica
     * dentro do quadro e o chão está embaixo.
     */
    @Test
    fun desenhaTodasAsPosesEmPng() {
        val dir = File("build/demo-shots").apply { mkdirs() }
        var count = 0
        for (ex in all.values) {
            ex.poses.indices.forEach { i ->
                val image = AwtDemoCanvas.render(ex, DemoTimeline.pose(ex, i))
                ImageIO.write(image, "png", File(dir, "${ex.id}-$i.png"))
                count++
                val background = DemoRenderer.background(ex) and 0xFFFFFF
                var orange = 0
                var different = 0
                for (y in 0 until image.height) {
                    for (x in 0 until image.width) {
                        val p = image.getRGB(x, y) and 0xFFFFFF
                        if (p != background) different++
                        if (near(p, 0xEB5B30, 12)) orange++
                    }
                }
                assertTrue(orange > 1500, "${ex.id}-$i: quase sem laranja ($orange)")
                assertTrue(different < image.width * image.height * 3 / 4, "${ex.id}-$i: quadro quase todo coberto")
                // Canto de cima é fundo; faixa de baixo é chão (fundo escurecido pela tinta a 13%).
                assertEquals(background, image.getRGB(1, 1) and 0xFFFFFF, "${ex.id}-$i")
                assertTrue((image.getRGB(1, image.height - 2) and 0xFFFFFF) != background, "${ex.id}-$i: sem chão")
            }
        }
        // Caras e cabelo em movimento, para conferir esforço, piscada e atraso do cabelo.
        val looks = mapOf(
            "esforco" to DemoLook(effort = true, time = .3f, glow = .8f),
            "pisca" to DemoLook(blink = true, glow = .3f),
            "cabelo" to DemoLook(hairLag = 24f, hairStretch = 20f, glow = 0f),
        )
        for (id in listOf("agachamento_goblet", "elevacao_lateral_halteres", "supino_halteres_reto")) {
            val ex = all.getValue(id)
            for ((name, look) in looks) {
                val image = AwtDemoCanvas.render(ex, DemoTimeline.at(ex, ex.totalSeconds * .3f).pose, look)
                ImageIO.write(image, "png", File(dir, "cara-$id-$name.png"))
            }
        }
        assertEquals(68, count)
        // Números da linha do tempo e dos limites, para comparar com os do motor de referência.
        val numbers = all.values.joinToString(",\n", "{\n", "\n}\n") { ex ->
            val b = ex.bounds
            val samples = listOf(0f, .37f, .5f, .81f).joinToString(",") { k ->
                val f = DemoTimeline.at(ex, ex.totalSeconds * k)
                val h = DemoRenderer.headCenter(ex, f.pose)
                val p = f.pose
                "{\"i\":${f.phaseIndex},\"t\":${f.secondsInPhase},\"conta\":${f.count},\"H\":[${h.x},${h.y}]," +
                    "\"q\":[${p.hip.x},${p.hip.y}],\"m\":[${p.hand.x},${p.hand.y}],\"m2\":[${p.hand2.x},${p.hand2.y}]," +
                    "\"p\":[${p.ankle.x},${p.ankle.y}],\"p2\":[${p.ankle2.x},${p.ankle2.y}],\"pe\":${p.foot},\"pe2\":${p.foot2}}"
            }
            "\"${ex.id}\":{\"lim\":[${b.left},${b.top},${b.right},${b.bottom}],\"total\":${ex.totalSeconds},\"q\":[$samples]}"
        }
        File(dir, "numeros.json").writeText(numbers)
        // Dois quadros grandes, para conferir os detalhes miúdos (olhos, dentes, faixa, tênis).
        val squat = all.getValue("agachamento_goblet")
        val big = AwtDemoCanvas.render(squat, DemoTimeline.at(squat, 3.4f).pose, looks.getValue("esforco"), 900, 900)
        ImageIO.write(big, "png", File(dir, "zoom-agachamento_goblet.png"))
        val pullUp = all.getValue("barra_fixa_elastico")
        ImageIO.write(AwtDemoCanvas.render(pullUp, DemoTimeline.pose(pullUp, 1), DemoLook(), 900, 900), "png", File(dir, "zoom-barra_fixa_elastico.png"))
        // O tocador passo a passo (60 quadros por segundo), para comparar com o `Tocador` do protótipo.
        val trace = listOf("agachamento_goblet", "prancha", "dead_bug").joinToString(",\n", "{\n", "\n}\n") { id ->
            val player = DemoPlayer(all.getValue(id), random = { .5f })
            val rows = (0 until 900).joinToString(",") {
                val f = player.step(1f / 60)
                val l = player.look
                "[${player.seconds},${player.rep},${l.hairLag},${l.hairStretch},${l.glow},${if (l.effort) 1 else 0}," +
                    "${if (l.blink) 1 else 0},${f.pose.hip.y}]"
            }
            "\"$id\":[$rows]"
        }
        File(dir, "tocador.json").writeText(trace)
        println("demo-shots: $count poses em ${dir.absolutePath}")
    }

    private fun near(a: Int, b: Int, tolerance: Int): Boolean =
        abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) <= tolerance &&
            abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) <= tolerance &&
            abs((a and 0xFF) - (b and 0xFF)) <= tolerance
}
