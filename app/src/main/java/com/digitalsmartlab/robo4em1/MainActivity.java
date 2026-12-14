package com.digitalsmartlab.robo4em1;

import android.app.Activity;
import android.os.Bundle;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String BACKEND_URL = "https://robo-4-em-1-api.fabianovasconcelos260.workers.dev/api/chat";
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final int bg = Color.rgb(10, 9, 17);
    private final int panel = Color.rgb(25, 20, 39);
    private final int purple = Color.rgb(153, 92, 255);
    private final int white = Color.rgb(246, 243, 255);
    private final int muted = Color.rgb(184, 174, 204);
    private LinearLayout root, messages;
    private EditText input;
    private String selectedAgent = "Cérebro";
    private TextView currentAgent;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        buildScreen();
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(0, 5, 0, 5);
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root = column();
        root.setPadding(20, 22, 20, 28);
        root.setBackgroundColor(bg);
        scroll.addView(root);
        setContentView(scroll);

        root.addView(text("ROBÔ 4 EM 1", 27, white, true));
        root.addView(text("SEU CENTRO DE OPERAÇÕES DIGITAIS", 10, purple, true));
        root.addView(text("Quatro assistentes para organizar seu negócio.", 14, muted, false));
        addSpace(root, 18);
        root.addView(text("ESCOLHA UM AGENTE", 13, muted, true));
        addAgent("🎨  Criadora", "Planeja produtos digitais e ofertas", "Criadora");
        addAgent("💰  Vendedora", "Cria mensagens e textos de venda", "Vendedora");
        addAgent("📣  Marketing", "Cria roteiros e conteúdo de divulgação", "Marketing");
        addAgent("🧠  Cérebro", "Organiza tarefas e próximos passos", "Cérebro");

        addSpace(root, 18);
        root.addView(text("ÁREA DE TRABALHO", 16, white, true));
        currentAgent = text("Agente selecionado: " + selectedAgent, 12, purple, true);
        root.addView(currentAgent);
        messages = column();
        messages.setPadding(12, 10, 12, 10);
        messages.setBackground(shape(panel, 18));
        root.addView(messages, new LinearLayout.LayoutParams(-1, -2));
        addMessage("ROBÔ 4 EM 1: Olá! Escolha um agente, descreva o que precisa e toque em GERAR.");
        input = new EditText(this);
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setTextColor(white);
        input.setHintTextColor(muted);
        input.setHint("Ex.: quero criar um ebook de receitas para iniciantes");
        input.setPadding(14, 10, 14, 10);
        input.setBackground(shape(panel, 14));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
        ip.topMargin = 10;
        root.addView(input, ip);
        Button send = button("GERAR CONTEÚDO");
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = 8;
        root.addView(send, sp);
        send.setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            if (value.isEmpty()) {
                Toast.makeText(this, "Escreva o que você precisa primeiro.", Toast.LENGTH_SHORT).show();
                return;
            }
            addMessage("VOCÊ: " + value);
            if (BACKEND_URL.contains("CONFIGURE-WORKER-URL")) {
                addMessage("Sistema: publique o servidor na nuvem e configure a URL para ativar a IA.");
                return;
            }
            input.setText("");
            send.setEnabled(false);
            send.setText("Consultando a IA...");
            sendToCloud(value, send);
        });
        Button copy = button("COPIAR ÚLTIMA RESPOSTA");
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = 7;
        root.addView(copy, cp);
        copy.setOnClickListener(v -> copyLastAnswer());

        addSpace(root, 22);
        root.addView(text("CATÁLOGO DE IDEIAS DE PRODUTOS", 16, white, true));
        root.addView(text("Sugestões editáveis • sem checkout ou pagamento", 11, muted, false));
        String[][] products = {
            {"Pack 100 Prompts de IA", "US$ 19.99"},
            {"Ebook Guia de Organização Financeira", "US$ 9.99"},
            {"Pack 50 Templates para Canva", "US$ 14.99"},
            {"Mini-curso de Vídeos Curtos", "US$ 29.99"},
            {"Planilha de Controle de Gastos", "US$ 9.99"},
            {"Pack de Presets para Fotos", "US$ 12.99"},
            {"Ebook de Receitas Econômicas", "US$ 9.99"},
            {"Pack de Legendas para Redes Sociais", "US$ 7.99"},
            {"Kit de Planejamento Semanal", "US$ 8.99"},
            {"Serviço de Edição de Vídeos", "US$ 39.99"}
        };
        for (String[] p : products) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(13, 12, 13, 12);
            row.setBackground(shape(panel, 13));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = 7;
            root.addView(row, rp);
            TextView name = text(p[0], 13, white, true);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(text(p[1], 12, purple, true));
        }
        addSpace(root, 18);
        root.addView(text("IA conectada pela nuvem • requer servidor publicado e chave configurada.", 11, muted, false));
    }

    private void addAgent(String title, String subtitle, String agent) {
        LinearLayout card = column();
        card.setPadding(14, 11, 14, 11);
        card.setBackground(shape(panel, 14));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = 8;
        root.addView(card, p);
        card.addView(text(title, 15, white, true));
        card.addView(text(subtitle, 12, muted, false));
        card.setOnClickListener(v -> {
            selectedAgent = agent;
            currentAgent.setText("Agente selecionado: " + selectedAgent);
            addMessage("Sistema: agente " + selectedAgent + " selecionado.");
        });
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(shape(purple, 14));
        return b;
    }

    private void addMessage(String value) {
        TextView t = text(value, 13, white, false);
        t.setPadding(4, 7, 4, 7);
        messages.addView(t);
    }

    private String agentKey() {
        if (selectedAgent.equals("Criadora")) return "criadora";
        if (selectedAgent.equals("Vendedora")) return "vendedora";
        if (selectedAgent.equals("Marketing")) return "marketing";
        return "cerebro";
    }

    private void sendToCloud(String message, Button send) {
        network.execute(() -> {
            HttpURLConnection connection = null;
            String result;
            try {
                connection = (HttpURLConnection) new URL(BACKEND_URL).openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(45000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                JSONObject payload = new JSONObject();
                payload.put("agent", agentKey());
                payload.put("message", message);
                try (OutputStream out = connection.getOutputStream()) { out.write(payload.toString().getBytes(StandardCharsets.UTF_8)); }
                int status = connection.getResponseCode();
                InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
                StringBuilder raw = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) raw.append(line);
                }
                JSONObject data = new JSONObject(raw.toString());
                if (data.optBoolean("ok")) result = data.optString("answer", "A IA não retornou texto.");
                else result = data.optString("error", "Falha ao consultar a IA.") + " (HTTP " + status + ")";
            } catch (Exception e) {
                result = "Não foi possível conectar ao servidor. Verifique a internet e a URL configurada.";
            } finally {
                if (connection != null) connection.disconnect();
            }
            final String answer = result;
            runOnUiThread(() -> {
                addMessage(selectedAgent.toUpperCase() + ":\n" + answer);
                send.setEnabled(true);
                send.setText("GERAR CONTEÚDO");
            });
        });
    }

    @Override protected void onDestroy() {
        network.shutdownNow();
        super.onDestroy();
    }

    private String generate(String subject) {
        String topic = subject.trim();
        if (selectedAgent.equals("Criadora")) {
            return "IDEIA DE PRODUTO\n" +
                "Tema: " + topic + "\n\n" +
                "Público: pessoas que precisam de uma solução prática relacionada a esse tema.\n" +
                "Formato sugerido: ebook curto acompanhado de checklist ou modelo editável.\n" +
                "Promessa: ajudar o comprador a dar os primeiros passos com orientações claras, sem prometer resultados garantidos.\n" +
                "Estrutura: 1) introdução; 2) passo a passo; 3) exemplos; 4) checklist final.\n" +
                "Preço inicial para testar: US$ 7 a US$ 19.\n" +
                "Próxima ação: validar o interesse do público antes de produzir o material completo.";
        }
        if (selectedAgent.equals("Vendedora")) {
            return "MENSAGEM DE VENDA\n" +
                "Você está procurando uma maneira prática de resolver: " + topic + "?\n\n" +
                "Preparei uma solução com orientações diretas, exemplos e materiais de apoio para facilitar sua jornada. Você pode conhecer o conteúdo, avaliar se ele atende à sua necessidade e decidir sem compromisso.\n\n" +
                "Antes de publicar: informe exatamente o que está incluído, o preço real, as condições e como o cliente receberá o produto. Não anuncie resultados garantidos nem pagamentos que não foram confirmados.";
        }
        if (selectedAgent.equals("Marketing")) {
            return "ROTEIRO DE VÍDEO CURTO (30 SEGUNDOS)\n" +
                "Gancho (0–5s): Você quer entender melhor " + topic + "?\n" +
                "Dica (5–18s): apresente uma orientação simples e útil sobre o assunto, com um exemplo real.\n" +
                "Contexto (18–25s): explique como um guia ou material pode ajudar a organizar os próximos passos.\n" +
                "Chamada (25–30s): Salve este vídeo e confira os detalhes no perfil.\n\n" +
                "LEGENDA: Um passo de cada vez. Comece aprendendo o básico sobre " + topic + " e escolha uma ação prática para hoje.\n" +
                "HASHTAGS: #dicas #aprendizado #produtividade #empreendedorismo";
        }
        return "PLANO DE AÇÃO\n" +
            "Objetivo informado: " + topic + "\n\n" +
            "1. Defina o resultado que deseja alcançar.\n" +
            "2. Divida o objetivo em uma tarefa pequena e executável.\n" +
            "3. Reúna apenas os recursos necessários para essa tarefa.\n" +
            "4. Execute uma primeira versão simples.\n" +
            "5. Confira o resultado e corrija o que não funcionou.\n\n" +
            "PRIORIDADE AGORA: escolha a primeira tarefa que pode ser concluída hoje. Evite começar várias coisas ao mesmo tempo.";
    }

    private void copyLastAnswer() {
        if (messages.getChildCount() < 2) return;
        TextView last = (TextView) messages.getChildAt(messages.getChildCount() - 1);
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Resposta ROBÔ 4 EM 1", last.getText()));
        Toast.makeText(this, "Resposta copiada.", Toast.LENGTH_SHORT).show();
    }

    private void addSpace(LinearLayout parent, int height) {
        View v = new View(this);
        parent.addView(v, new LinearLayout.LayoutParams(1, height));
    }
}
