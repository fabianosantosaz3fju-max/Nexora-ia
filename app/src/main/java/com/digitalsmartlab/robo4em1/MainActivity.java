package com.digitalsmartlab.robo4em1;

import android.app.Activity;
import android.os.Bundle;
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

public class MainActivity extends Activity {
    private final int bg = Color.rgb(10, 9, 17);
    private final int panel = Color.rgb(25, 20, 39);
    private final int purple = Color.rgb(153, 92, 255);
    private final int white = Color.rgb(246, 243, 255);
    private final int muted = Color.rgb(184, 174, 204);
    private LinearLayout root;
    private LinearLayout messages;
    private String selectedAgent = "Cérebro";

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

        TextView brand = text("ROBÔ 4 EM 1", 27, white, true);
        root.addView(brand);
        root.addView(text("SEU CENTRO DE OPERAÇÕES DIGITAIS", 10, purple, true));
        root.addView(text("Quatro assistentes. Um só aplicativo.", 14, muted, false));
        addSpace(root, 18);

        root.addView(text("SEUS 4 AGENTES", 13, muted, true));
        addAgent("🎨  Criadora", "Produtos digitais, ideias e ofertas", "Criadora");
        addAgent("💰  Vendedora", "Atendimento e textos comerciais", "Vendedora");
        addAgent("📣  Marketing", "Roteiros, títulos e divulgação", "Marketing");
        addAgent("🧠  Cérebro", "Coordena tarefas e próximos passos", "Cérebro");

        addSpace(root, 18);
        root.addView(text("CHAT COM O AGENTE", 16, white, true));
        TextView current = text("Agente selecionado: " + selectedAgent, 12, purple, true);
        current.setTag("currentAgent");
        root.addView(current);
        messages = column();
        messages.setPadding(12, 10, 12, 10);
        messages.setBackground(shape(panel, 18));
        root.addView(messages, new LinearLayout.LayoutParams(-1, -2));
        addMessage("Olá! Sou o Cérebro. Escolha um agente e envie sua primeira mensagem.");
        EditText input = new EditText(this);
        input.setSingleLine(false);
        input.setTextColor(white);
        input.setHintTextColor(muted);
        input.setHint("Digite sua mensagem...");
        input.setPadding(14, 10, 14, 10);
        input.setBackground(shape(panel, 14));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
        ip.topMargin = 10;
        root.addView(input, ip);
        Button send = button("ENVIAR MENSAGEM");
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = 8;
        root.addView(send, sp);
        send.setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            if (value.isEmpty()) return;
            addMessage("Você: " + value);
            addMessage(selectedAgent + ": " + reply(value));
            input.setText("");
        });

        addSpace(root, 22);
        root.addView(text("CATÁLOGO DE PRODUTOS", 16, white, true));
        root.addView(text("Valores de referência • sem checkout integrado", 11, muted, false));
        String[][] products = {
            {"Pack 100 Prompts IA", "US$ 19.99"},
            {"Ebook Guia Renda Extra", "US$ 19.99"},
            {"Pack 50 Templates Canva", "US$ 19.99"},
            {"Curso Rápido TikTok", "US$ 29.99"},
            {"Planilha Financeira Premium", "US$ 19.99"},
            {"Pack 20 Presets Filtros", "US$ 19.99"},
            {"Ebook 30 Receitas Lucrativas", "US$ 19.99"},
            {"Pack Legendas Virais", "US$ 19.99"},
            {"Comunidade VIP", "US$ 29.99"},
            {"Serviço Edição de Vídeo", "US$ 39.99"}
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
        root.addView(text("Versão 1.0 • Chat demonstrativo local", 11, muted, false));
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
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                if (child instanceof TextView && "currentAgent".equals(child.getTag())) {
                    ((TextView) child).setText("Agente selecionado: " + selectedAgent);
                }
            }
            addMessage("Agente selecionado: " + selectedAgent);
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

    private String reply(String value) {
        String q = value.toLowerCase();
        if (selectedAgent.equals("Criadora"))
            return "Vamos transformar sua ideia em um produto digital. Defina o público, o problema que resolve e a entrega principal. (Resposta demonstrativa; IA online ainda não conectada.)";
        if (selectedAgent.equals("Vendedora"))
            return "Posso ajudar com uma abordagem comercial clara: apresente o benefício real, explique o que está incluído e convide a pessoa a conhecer a oferta. (Demonstração local.)";
        if (selectedAgent.equals("Marketing"))
            return "Sugestão: crie um vídeo curto com gancho inicial, uma dica prática e uma chamada para ação honesta. (Demonstração local.)";
        if (q.contains("produto") || q.contains("vender"))
            return "Comece escolhendo um produto do catálogo, descreva para quem ele serve e prepare uma oferta simples. (Demonstração local.)";
        return "Entendi. Posso ajudar a organizar isso em uma próxima ação simples. Conte um pouco mais sobre o resultado que deseja. (Chat demonstrativo local; IA online ainda não conectada.)";
    }

    private void addSpace(LinearLayout parent, int height) {
        View v = new View(this);
        parent.addView(v, new LinearLayout.LayoutParams(1, height));
    }
}
