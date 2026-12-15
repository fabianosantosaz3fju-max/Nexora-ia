package com.digitalsmartlab.robo4em1;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.os.Build;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String BACKEND_URL = "https://robo-4-em-1-api.fabianovasconcelos260.workers.dev/api/chat";
    private static final int REQUEST_CREATE_PDF = 7101;
    private static final int REQUEST_CREATE_TEXT = 7102;
    private String pendingTextExport = "";
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final int bg = Color.rgb(10, 9, 17), panel = Color.rgb(25, 20, 39);
    private final int purple = Color.rgb(153, 92, 255), white = Color.rgb(246, 243, 255);
    private final int muted = Color.rgb(184, 174, 204), green = Color.rgb(90, 220, 160);
    private LinearLayout root, content, logBox;
    private EditText productInput, chatInput;
    private Button exportPdfButton;
    private TextView workflowStatus, workflowLog, chatMessages, pageTitle, apiStatusView;
    private String selectedAgent = "Cérebro";
    private String lastAnswer = "";
    private boolean workflowRunning = false;
    private boolean singleAgentRunning = false;
    private String currentPage = "Início";
    private SharedPreferences projectPrefs;
    private String savedTopic = "";
    private String savedWorkflowLog = "";
    private String savedProductContent = "";
    private boolean productReviewed = false;
    private String currentProjectId = "";
    private String savedNextAgent = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        projectPrefs = getSharedPreferences("robo4em1_projects", MODE_PRIVATE);
        savedTopic = projectPrefs.getString("saved_topic", "");
        savedWorkflowLog = projectPrefs.getString("saved_workflow_log", "");
        savedProductContent = projectPrefs.getString("saved_product_content", "");
        productReviewed = projectPrefs.getBoolean("product_reviewed", false);
        currentProjectId = projectPrefs.getString("current_project_id", "");
        savedNextAgent = projectPrefs.getString("saved_next_agent", "");
        lastAnswer = projectPrefs.getString("last_answer", savedWorkflowLog);
        showPage("Início");
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d;
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(0, 5, 0, 5); return t;
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private void space(LinearLayout parent, int h) { View v = new View(this); parent.addView(v, new LinearLayout.LayoutParams(1,h)); }
    private Button button(String label) {
        Button b = new Button(this); b.setText(label); b.setTextColor(Color.WHITE); b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD); b.setBackground(shape(purple, 14)); return b;
    }
    private EditText edit(String hint, int lines) {
        EditText e = new EditText(this); e.setHint(hint); e.setTextColor(white); e.setHintTextColor(muted);
        e.setMinLines(lines); e.setSingleLine(lines == 1); e.setPadding(14, 10, 14, 10); e.setBackground(shape(panel, 14)); return e;
    }
    private void showPage(String page) {
        currentPage = page;
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true);
        root = column(); root.setPadding(18, 18, 18, 16); root.setBackgroundColor(bg);
        scroll.addView(root);
        LinearLayout shell = column(); shell.setBackgroundColor(bg);
        // Respeita a barra de status (horário) e a barra de navegação do Android.
        // O conteúdo rola na área central; a navegação permanece acima dos botões do sistema.
        shell.setOnApplyWindowInsetsListener((view, insets) -> {
            int topInset = 0, bottomInset = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout()
                );
                topInset = bars.top;
                bottomInset = bars.bottom;
            } else {
                topInset = insets.getSystemWindowInsetTop();
                bottomInset = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(0, topInset, 0, bottomInset);
            return insets;
        });
        shell.addView(scroll, new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav = row(); nav.setPadding(5,5,5,5); nav.setBackgroundColor(panel);
        String[] tabs = {"Início","Produto","Marketing","Vendas","Clientes","Equipe","Projetos"};
        for (String tab : tabs) {
            Button b = new Button(this); b.setText(tab); b.setAllCaps(false); b.setTextSize(10);
            b.setTextColor(page.equals(tab) ? white : muted); b.setTextSize(9); b.setBackgroundColor(Color.TRANSPARENT);
            nav.addView(b,new LinearLayout.LayoutParams(0,52,1)); b.setOnClickListener(v -> showPage(tab));
        }
        shell.addView(nav,new LinearLayout.LayoutParams(-1,-2)); setContentView(shell);
        root.addView(text("ROBÔ 4 EM 1",25,white,true));
        root.addView(text("CENTRO DE OPERAÇÕES DIGITAIS",10,purple,true));
        space(root,10);
        if (page.equals("Início")) buildHome();
        else if (page.equals("Produto")) buildProduct();
        else if (page.equals("Marketing")) buildMarketing();
        else if (page.equals("Vendas")) buildSales();
        else if (page.equals("Projetos")) buildProjects();
        else if (page.equals("Clientes")) buildLeads();
        else buildTeam();
    }
    private void heading(String title, String subtitle) {
        root.addView(text(title,21,white,true));
        root.addView(text(subtitle,13,muted,false));
        space(root,12);
    }
    private int dp(float value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    private class BrandCover extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        BrandCover(Context context) { super(context); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w=getWidth(), h=getHeight();
            p.setShader(new LinearGradient(0,0,w,h, new int[]{Color.rgb(5,10,25),Color.rgb(12,8,28),Color.rgb(3,12,25)},null,Shader.TileMode.CLAMP));
            c.drawRoundRect(0,0,w,h,dp(18),dp(18),p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(1.2f));
            p.setShader(new LinearGradient(0,0,w,h,Color.rgb(0,190,255),Color.rgb(170,45,255),Shader.TileMode.CLAMP));
            c.drawRoundRect(dp(1),dp(1),w-dp(1),h-dp(1),dp(18),dp(18),p); p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(0,160,255)); p.setAlpha(90); c.drawRect(0,0,dp(5),h,p);
            float cx=w/2f, iconY=h*.27f;
            p.setTypeface(Typeface.create("sans-serif-black",Typeface.BOLD)); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(h*.34f);
            p.setShader(new LinearGradient(cx-h*.2f,iconY-h*.2f,cx+h*.2f,iconY+h*.2f,Color.WHITE,Color.rgb(0,175,255),Shader.TileMode.CLAMP));
            c.drawText("D",cx,iconY+h*.12f,p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(2)); p.setColor(Color.rgb(155,70,255));
            c.drawCircle(cx,iconY-h*.02f,h*.19f,p); p.setStyle(Paint.Style.FILL);
            Path play=new Path(); play.moveTo(cx-h*.035f,iconY-h*.07f); play.lineTo(cx+h*.07f,iconY); play.lineTo(cx-h*.035f,iconY+h*.07f); play.close();
            p.setShader(new LinearGradient(cx-h*.03f,iconY,cx+h*.07f,iconY,Color.rgb(0,220,255),Color.rgb(155,65,255),Shader.TileMode.CLAMP)); c.drawPath(play,p); p.setShader(null);
            p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD)); p.setTextSize(h*.145f); p.setTextAlign(Paint.Align.CENTER);
            p.setColor(Color.WHITE); c.drawText("Digital",cx,h*.63f,p);
            p.setShader(new LinearGradient(cx-h*.3f,h*.66f,cx+h*.3f,h*.66f,Color.rgb(0,205,255),Color.rgb(0,125,230),Shader.TileMode.CLAMP));
            c.drawText("Smart Lab",cx,h*.79f,p); p.setShader(null);
            p.setTextSize(h*.052f); p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL)); p.setColor(Color.rgb(195,205,225));
            c.drawText("INOVAÇÃO  •  PRODUTIVIDADE  •  LUCRO",cx,h*.91f,p);
        }
    }

    private void buildHome() {
        root.addView(new BrandCover(this), new LinearLayout.LayoutParams(-1, dp(220)));
        space(root,12);
        heading("Painel de controle","Acompanhe as quatro IAs e inicie uma operação completa.");
        LinearLayout status = column(); status.setPadding(15,14,15,14); status.setBackground(shape(panel,16));
        status.addView(text("EQUIPE DE INTELIGÊNCIA ARTIFICIAL",12,purple,true));
        status.addView(text("Criadora  •  Vendedora  •  Marketing  •  Cérebro",14,white,true));
        apiStatusView = text("Verificando conexão com o servidor...",11,muted,false);
        status.addView(apiStatusView);
        root.addView(status);
        checkApiHealth(apiStatusView);
        space(root,14);
        Button start = button(workflowRunning ? "OPERAÇÃO EM ANDAMENTO..." : "▶  LIGAR AS IAs");
        start.setTextSize(17); root.addView(start,new LinearLayout.LayoutParams(-1,60));
        start.setOnClickListener(v -> showPage("Produto"));
        space(root,10);
        root.addView(text("O botão abre a criação do produto. Informe o tema e inicie a operação para ver cada agente trabalhar.",12,muted,false));
        space(root,18);
        root.addView(text("ATALHOS",15,white,true));
        addShortcut("📦  Criar produto digital","Ideia, estrutura e conteúdo", "Produto");
        addShortcut("📣  Preparar divulgação","Roteiros, legendas e campanha","Marketing");
        addShortcut("💬  Preparar vendas","Oferta e atendimento honesto","Vendas");
        addShortcut("👥  Clientes e oportunidades","Cadastrar e acompanhar interessados","Clientes");
        addShortcut("🤖  Ver equipe de IAs","Funções e andamento","Equipe");
        addShortcut("🗂  Meus projetos","Abrir produtos já criados e salvos","Projetos");
        if (!lastAnswer.isEmpty()) { space(root,15); root.addView(text("ÚLTIMO RESULTADO",14,purple,true)); root.addView(text(lastAnswer,12,white,false)); }
    }
    private void checkApiHealth(TextView target) {
        network.execute(() -> {
            String status;
            int color;
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(BACKEND_URL.replace("/api/chat", "/health")).openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                int code = connection.getResponseCode();
                InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                StringBuilder raw = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) raw.append(line);
                }
                JSONObject data = new JSONObject(raw.toString());
                if (code == 200 && data.optBoolean("ok") && data.optBoolean("aiConfigured")) {
                    boolean rateLimitActive = data.optBoolean("rateLimitConfigured", false);
                    status = rateLimitActive
                        ? "Servidor online • IA configurada • proteção por IP configurada"
                        : "Servidor online • IA configurada • proteção por IP pendente";
                    color = rateLimitActive ? green : Color.rgb(255, 190, 90);
                } else if (code == 200 && data.optBoolean("ok")) {
                    status = "Servidor online • chave da IA não configurada";
                    color = Color.rgb(255, 190, 90);
                } else {
                    status = "Servidor indisponível no momento (HTTP " + code + ")";
                    color = Color.rgb(255, 150, 130);
                }
            } catch (Exception e) {
                status = "Não foi possível verificar o servidor. Confira a internet.";
                color = Color.rgb(255, 150, 130);
            } finally {
                if (connection != null) connection.disconnect();
            }
            final String result = status;
            final int resultColor = color;
            runOnUiThread(() -> {
                if (!isFinishing() && target != null) {
                    target.setText(result);
                    target.setTextColor(resultColor);
                }
            });
        });
    }

    private void addShortcut(String title, String sub, String page) {
        LinearLayout c = column(); c.setPadding(13,10,13,10); c.setBackground(shape(panel,13));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2); p.topMargin=7; root.addView(c,p);
        c.addView(text(title,14,white,true)); c.addView(text(sub,11,muted,false)); c.setOnClickListener(v -> showPage(page));
    }
    private void buildProduct() {
        heading("Fábrica de produtos","As quatro IAs trabalham em sequência para desenvolver uma primeira versão do produto.");
        root.addView(text("Qual produto você quer criar?",13,white,true));
        productInput = edit("Ex.: ebook de receitas econômicas para iniciantes",3);
        productInput.setText(savedTopic);
        root.addView(productInput,new LinearLayout.LayoutParams(-1,-2));
        space(root,10);
        Button launch = button("▶  LIGAR AS IAs E CRIAR PRODUTO");
        root.addView(launch,new LinearLayout.LayoutParams(-1,58));
        launch.setOnClickListener(v -> startWorkflow(launch, false));
        Button resume = button(savedNextAgent.isEmpty() ? "↻  CONTINUAR PROJETO INTERROMPIDO" : "↻  CONTINUAR A PARTIR DE " + savedNextAgent.toUpperCase());
        boolean canResume = !savedTopic.trim().isEmpty() && (savedWorkflowLog.contains("Falha na etapa") || projectPrefs.getBoolean("workflow_in_progress", false));
        resume.setEnabled(canResume && !workflowRunning);
        space(root,8); root.addView(resume,new LinearLayout.LayoutParams(-1,50));
        resume.setOnClickListener(v -> startWorkflow(launch, true));
        space(root,14);
        workflowStatus = text(workflowRunning ? "Operação em andamento..." : (savedWorkflowLog.isEmpty() ? "Aguardando sua solicitação." : "Último projeto salvo neste aparelho."),13,green,true);
        if (!workflowRunning && !savedNextAgent.isEmpty()) workflowStatus.setText("Retomada disponível • próxima etapa: " + savedNextAgent);
        root.addView(workflowStatus);
        workflowLog = text(savedWorkflowLog.isEmpty() ? "Quando iniciar, você verá as etapas da Criadora, Vendedora, Marketing e Cérebro aqui." : savedWorkflowLog,12,white,false);
        workflowLog.setPadding(12,12,12,12); workflowLog.setBackground(shape(panel,14)); root.addView(workflowLog);
        space(root,12);
        TextView reviewStatus = text(productReviewed ? "✓ Conteúdo revisado por você." : "Revisão pendente: confira o material antes de publicar.",12,productReviewed ? green : muted,true);
        root.addView(reviewStatus);
        Button reviewButton = button(productReviewed ? "DESMARCAR COMO REVISADO" : "✓  MARCAR CONTEÚDO COMO REVISADO");
        reviewButton.setEnabled(!savedProductContent.trim().isEmpty() && !workflowRunning);
        space(root,8); root.addView(reviewButton,new LinearLayout.LayoutParams(-1,48));
        reviewButton.setOnClickListener(v -> {
            productReviewed = !productReviewed;
            projectPrefs.edit().putBoolean("product_reviewed", productReviewed).apply();
            updateLatestProjectReview();
            showPage("Produto");
        });
        exportPdfButton = button("📄  EXPORTAR PROJETO EM PDF");
        exportPdfButton.setEnabled(!savedWorkflowLog.isEmpty());
        space(root,10); root.addView(exportPdfButton,new LinearLayout.LayoutParams(-1,54));
        exportPdfButton.setOnClickListener(v -> createPdfExport());
        Button shareProjectButton = button("COMPARTILHAR PROJETO");
        shareProjectButton.setEnabled(!savedWorkflowLog.isEmpty());
        space(root, 8); root.addView(shareProjectButton, new LinearLayout.LayoutParams(-1, 50));
        shareProjectButton.setOnClickListener(v -> shareCurrentProject());
        root.addView(text("O que a operação prepara",14,white,true));
        root.addView(text("• Conceito e público do produto\n• Estrutura e conteúdo inicial\n• Oferta e preço sugerido para validação\n• Roteiro, legenda e plano de divulgação\n• Próximas ações e itens que precisam da sua aprovação",12,muted,false));
        if (workflowRunning) launch.setEnabled(false);
    }
    private void shareCurrentProject() {
        if (savedWorkflowLog == null || savedWorkflowLog.trim().isEmpty()) {
            Toast.makeText(this, "Ainda não existe conteúdo para compartilhar.", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, savedTopic.isEmpty() ? "Projeto digital" : savedTopic);
        share.putExtra(Intent.EXTRA_TEXT, "PROJETO: " + savedTopic + "\n\n" + savedWorkflowLog);
        startActivity(Intent.createChooser(share, "Compartilhar projeto"));
    }

    private void createPdfExport() {
        if (savedWorkflowLog == null || savedWorkflowLog.trim().isEmpty()) {
            Toast.makeText(this, "Ainda não existe um projeto para exportar.", Toast.LENGTH_SHORT).show();
            return;
        }
        final String content = savedProductContent == null ? "" : savedProductContent.trim();
        ArrayList<String> issues = new ArrayList<>();
        if (content.length() < 900) issues.add("O conteúdo está curto para uma edição inicial completa.");
        String lower = content.toLowerCase(java.util.Locale.ROOT);
        String[] required = {"sumário", "introdução", "capítulo", "checklist", "conclusão"};
        for (String section : required) {
            if (!lower.contains(section)) issues.add("Seção não identificada: " + section + ".");
        }
        if (content.contains("[AVISO: a resposta atingiu o limite de tamanho e pode estar incompleta.]")) {
            issues.add("A resposta da Criadora foi sinalizada como possivelmente incompleta.");
        }
        if (!productReviewed) issues.add("O conteúdo ainda não foi marcado como revisado por você.");
        if (!issues.isEmpty()) {
            StringBuilder warning = new StringBuilder("A verificação automática encontrou pontos para revisar:\n\n");
            for (String issue : issues) warning.append("• ").append(issue).append("\n");
            warning.append("\nA verificação é estrutural e não confirma a exatidão dos fatos. Você pode voltar e revisar ou exportar identificado como rascunho.");
            new AlertDialog.Builder(this)
                .setTitle("Revisão recomendada")
                .setMessage(warning.toString())
                .setNegativeButton("VOLTAR E REVISAR", (dialog, which) -> dialog.dismiss())
                .setPositiveButton("EXPORTAR COMO RASCUNHO", (dialog, which) -> launchPdfDocument())
                .show();
            return;
        }
        launchPdfDocument();
    }

    private void launchPdfDocument() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/pdf");
        intent.putExtra(Intent.EXTRA_TITLE, "Projeto_Robo_4_em_1.pdf");
        startActivityForResult(intent, REQUEST_CREATE_PDF);
    }

    private void createTextExport(String value, String filename) {
        if (value == null || value.trim().isEmpty() || value.equals("O resultado aparecerá aqui.") || value.equals("A oferta aparecerá aqui.")) {
            Toast.makeText(this, "Gere o conteúdo antes de exportar.", Toast.LENGTH_SHORT).show();
            return;
        }
        pendingTextExport = value;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(filename != null && filename.toLowerCase(java.util.Locale.ROOT).endsWith(".csv") ? "text/csv" : "text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, filename);
        startActivityForResult(intent, REQUEST_CREATE_TEXT);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CREATE_TEXT) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            try (OutputStream output = getContentResolver().openOutputStream(data.getData())) {
                if (output == null) throw new Exception("Não foi possível abrir o destino escolhido.");
                output.write(pendingTextExport.getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "Arquivo de texto salvo.", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Erro ao salvar arquivo: " + e.getMessage(), Toast.LENGTH_LONG).show();
            } finally {
                pendingTextExport = "";
            }
            return;
        }
        if (requestCode != REQUEST_CREATE_PDF || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri destination = data.getData();
        PdfDocument document = new PdfDocument();
        try {
            final int pageWidth = 595, pageHeight = 842, margin = 48;
            Paint background = new Paint();
            background.setColor(Color.WHITE);
            Paint accent = new Paint(Paint.ANTI_ALIAS_FLAG);
            accent.setColor(Color.rgb(119, 69, 205));
            Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
            title.setColor(Color.rgb(42, 30, 60));
            title.setTextSize(25f);
            title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            Paint section = new Paint(Paint.ANTI_ALIAS_FLAG);
            section.setColor(Color.rgb(105, 55, 180));
            section.setTextSize(13f);
            section.setTypeface(Typeface.DEFAULT_BOLD);
            Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
            body.setColor(Color.rgb(48, 43, 57));
            body.setTextSize(10.5f);
            Paint footer = new Paint(Paint.ANTI_ALIAS_FLAG);
            footer.setColor(Color.GRAY);
            footer.setTextSize(8f);

            // Capa do produto.
            PdfDocument.PageInfo coverInfo = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create();
            PdfDocument.Page cover = document.startPage(coverInfo);
            android.graphics.Canvas coverCanvas = cover.getCanvas();
            coverCanvas.drawRect(0, 0, pageWidth, pageHeight, background);
            coverCanvas.drawRect(0, 0, pageWidth, 13, accent);
            coverCanvas.drawText("DIGITAL SMART LAB", margin, 82, section);
            Paint coverLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
            coverLabel.setColor(Color.rgb(125, 112, 145));
            coverLabel.setTextSize(9f);
            coverLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            coverCanvas.drawText("ROBÔ 4 EM 1  •  MATERIAL DIGITAL", margin, 112, coverLabel);
            String coverTitle = savedTopic == null || savedTopic.trim().isEmpty() ? "Produto digital" : savedTopic.trim();
            ArrayList<String> coverLines = new ArrayList<>();
            String pending = coverTitle;
            while (!pending.isEmpty()) {
                int count = title.breakText(pending, true, pageWidth - margin * 2, null);
                if (count <= 0) count = 1;
                int cut = count;
                if (count < pending.length()) {
                    int space = pending.lastIndexOf(' ', count);
                    if (space > 0) cut = space;
                }
                coverLines.add(pending.substring(0, cut).trim());
                pending = pending.substring(cut).trim();
            }
            float coverY = 190;
            for (String line : coverLines) {
                coverCanvas.drawText(line, margin, coverY, title);
                coverY += 34;
            }
            Paint subtitle = new Paint(Paint.ANTI_ALIAS_FLAG);
            subtitle.setColor(Color.rgb(115, 105, 130));
            subtitle.setTextSize(12f);
            coverCanvas.drawText("Material desenvolvido com apoio de inteligência artificial", margin, coverY + 24, subtitle);
            coverCanvas.drawRect(margin, coverY + 58, margin + 90, coverY + 62, accent);
            Paint meta = new Paint(Paint.ANTI_ALIAS_FLAG);
            meta.setColor(Color.rgb(112, 100, 132));
            meta.setTextSize(10f);
            String createdLabel = "Edição inicial  •  " + new java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault()).format(new java.util.Date());
            coverCanvas.drawText(createdLabel, margin, coverY + 91, meta);
            coverCanvas.drawText(productReviewed ? "CONTEÚDO REVISADO PELO USUÁRIO" : "RASCUNHO • REVISÃO PENDENTE", margin, pageHeight - 102, section);
            coverCanvas.drawText("Revise o conteúdo e valide as informações antes de publicar.", margin, pageHeight - 82, footer);
            coverCanvas.drawText("Digital Smart Lab • Robô 4 em 1", margin, pageHeight - 60, footer);
            document.finishPage(cover);

            // Organiza o registro em parágrafos, preservando títulos e quebrando por palavras.
            ArrayList<String> lines = new ArrayList<>();
            ArrayList<Boolean> headings = new ArrayList<>();
            String pdfContent = savedProductContent == null || savedProductContent.trim().isEmpty() ? savedWorkflowLog : "CONTEÚDO DO PRODUTO\\n\\n" + savedProductContent;
            String[] paragraphs = pdfContent.split("\\n", -1);
            for (String paragraph : paragraphs) {
                String value = paragraph.trim();
                if (value.isEmpty()) {
                    lines.add("");
                    headings.add(false);
                    continue;
                }
                boolean markdownHeading = value.matches("^#{1,6}\\s+.*");
                boolean isHeading = markdownHeading || (value.equals(value.toUpperCase(java.util.Locale.ROOT))
                    && value.length() > 2 && value.length() < 90);
                if (markdownHeading) value = value.replaceFirst("^#{1,6}\\s+", "").trim();
                String remaining = value;
                while (!remaining.isEmpty()) {
                    Paint measure = isHeading ? section : body;
                    int count = measure.breakText(remaining, true, pageWidth - margin * 2, null);
                    if (count <= 0) count = 1;
                    int cut = count;
                    if (count < remaining.length()) {
                        int space = remaining.lastIndexOf(' ', count);
                        if (space > 0) cut = space;
                    }
                    lines.add(remaining.substring(0, cut).trim());
                    headings.add(isHeading);
                    remaining = remaining.substring(cut).trim();
                    if (isHeading) isHeading = false;
                }
            }

            // Calcula a página real de cada seção para montar o sumário.
            ArrayList<String> tocTitles = new ArrayList<>();
            ArrayList<Integer> tocPages = new ArrayList<>();
            int simulatedPage = 3;
            float simulatedY = 70;
            for (int i = 0; i < lines.size(); i++) {
                String entry = lines.get(i);
                boolean isHeading = headings.get(i);
                float needed = entry.isEmpty() ? 9 : (isHeading ? 25 : 16);
                if (simulatedY >= pageHeight - 58) {
                    simulatedPage++;
                    simulatedY = 70;
                }
                if (isHeading && !entry.isEmpty() && tocTitles.size() < 32) {
                    tocTitles.add(entry);
                    tocPages.add(simulatedPage);
                }
                simulatedY += needed;
            }

            // Página de sumário.
            PdfDocument.PageInfo tocInfo = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 2).create();
            PdfDocument.Page tocPage = document.startPage(tocInfo);
            android.graphics.Canvas tocCanvas = tocPage.getCanvas();
            tocCanvas.drawRect(0, 0, pageWidth, pageHeight, background);
            tocCanvas.drawRect(0, 0, pageWidth, 7, accent);
            tocCanvas.drawText("DIGITAL SMART LAB  /  " + coverTitle, margin, 34, footer);
            tocCanvas.drawLine(margin, 45, pageWidth - margin, 45, footer);
            Paint tocTitle = new Paint(Paint.ANTI_ALIAS_FLAG);
            tocTitle.setColor(Color.rgb(42, 30, 60));
            tocTitle.setTextSize(20f);
            tocTitle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            tocCanvas.drawText("SUMÁRIO", margin, 88, tocTitle);
            float tocY = 124;
            if (tocTitles.isEmpty()) {
                tocCanvas.drawText("Conteúdo organizado em sequência.", margin, tocY, body);
            } else {
                for (int i = 0; i < tocTitles.size() && tocY < pageHeight - 65; i++) {
                    String entry = tocTitles.get(i);
                    int pageRef = tocPages.get(i);
                    tocCanvas.drawText(entry, margin, tocY, body);
                    String pageText = String.valueOf(pageRef);
                    tocCanvas.drawText(pageText, pageWidth - margin - body.measureText(pageText), tocY, body);
                    tocY += 21;
                }
                if (tocTitles.size() > 32) {
                    tocCanvas.drawText("Demais seções seguem na ordem do conteúdo.", margin, tocY + 8, footer);
                }
            }
            tocCanvas.drawLine(margin, pageHeight - 43, pageWidth - margin, pageHeight - 43, footer);
            tocCanvas.drawText("Digital Smart Lab", margin, pageHeight - 27, footer);
            tocCanvas.drawText("Página 2", pageWidth - margin - footer.measureText("Página 2"), pageHeight - 27, footer);
            document.finishPage(tocPage);

            int pageNumber = 3;
            int index = 0;
            while (index < lines.size()) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create();
                PdfDocument.Page page = document.startPage(info);
                android.graphics.Canvas canvas = page.getCanvas();
                canvas.drawRect(0, 0, pageWidth, pageHeight, background);
                canvas.drawRect(0, 0, pageWidth, 7, accent);
                canvas.drawText("DIGITAL SMART LAB  /  " + coverTitle, margin, 34, footer);
                canvas.drawLine(margin, 45, pageWidth - margin, 45, footer);
                float y = 70;
                while (index < lines.size() && y < pageHeight - 58) {
                    String line = lines.get(index);
                    boolean isHeading = headings.get(index);
                    if (line.isEmpty()) {
                        y += 9;
                    } else if (isHeading) {
                        y += 5;
                        canvas.drawText(line, margin, y, section);
                        y += 20;
                    } else {
                        float textX = margin;
                        String displayLine = line;
                        if (line.startsWith("• ") || line.startsWith("- ")) {
                            textX += 10;
                            canvas.drawText("•", margin + 1, y, section);
                            displayLine = line.substring(2);
                        } else if (line.startsWith("  ")) {
                            textX += 10;
                            displayLine = line.trim();
                        }
                        canvas.drawText(displayLine, textX, y, body);
                        y += 16;
                    }
                    index++;
                }
                canvas.drawLine(margin, pageHeight - 43, pageWidth - margin, pageHeight - 43, footer);
                canvas.drawText("Digital Smart Lab", margin, pageHeight - 27, footer);
                String pageLabel = "Página " + pageNumber;
                canvas.drawText(pageLabel, pageWidth - margin - footer.measureText(pageLabel), pageHeight - 27, footer);
                document.finishPage(page);
                pageNumber++;
            }

            try (OutputStream output = getContentResolver().openOutputStream(destination)) {
                if (output == null) throw new Exception("Não foi possível abrir o destino escolhido.");
                document.writeTo(output);
            }
            Toast.makeText(this, "PDF organizado e salvo no local escolhido.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Erro ao criar PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
        } finally {
            document.close();
        }
    }

    private void buildMarketing() {
        heading("Marketing","Crie materiais para divulgar um produto já definido.");
        chatInput = edit("Descreva o produto e o público que deseja alcançar...",3); chatInput.setText(projectPrefs.getString("marketing_prompt", "")); root.addView(chatInput);
        Button run = button("GERAR PLANO DE MARKETING"); space(root,8); root.addView(run);
        TextView result = text(projectPrefs.getString("marketing_result", "O resultado aparecerá aqui."),12,white,false); result.setPadding(12,12,12,12); result.setBackground(shape(panel,14)); space(root,10); root.addView(result);
        Button copy = button("COPIAR MATERIAL DE MARKETING"); space(root,8); root.addView(copy);
        copy.setOnClickListener(v -> copyText(result.getText().toString(), "Material de marketing copiado."));
        Button export = button("SALVAR MARKETING EM ARQUIVO TXT"); space(root,8); root.addView(export);
        export.setOnClickListener(v -> createTextExport(result.getText().toString(), "Marketing_Digital_Smart_Lab.txt"));
        run.setOnClickListener(v -> runSingle("Marketing",chatInput.getText().toString(),run,result));
    }
    private void buildSales() {
        heading("Central de vendas","Prepare ofertas e atendimento. Publicação e recebimento de pagamentos ainda exigem plataformas externas.");
        chatInput = edit("Descreva o produto, preço e o que está incluído...",3); chatInput.setText(projectPrefs.getString("sales_prompt", "")); root.addView(chatInput);
        Button run = button("PREPARAR OFERTA DE VENDA"); space(root,8); root.addView(run);
        TextView result = text(projectPrefs.getString("sales_result", "A oferta aparecerá aqui."),12,white,false); result.setPadding(12,12,12,12); result.setBackground(shape(panel,14)); space(root,10); root.addView(result);
        Button copy = button("COPIAR OFERTA DE VENDA"); space(root,8); root.addView(copy);
        copy.setOnClickListener(v -> copyText(result.getText().toString(), "Oferta de venda copiada."));
        Button export = button("SALVAR OFERTA EM ARQUIVO TXT"); space(root,8); root.addView(export);
        export.setOnClickListener(v -> createTextExport(result.getText().toString(), "Oferta_de_Venda_Digital_Smart_Lab.txt"));
        run.setOnClickListener(v -> runSingle("Vendedora",chatInput.getText().toString(),run,result));
    }
    private void buildProjects() {
        heading("Meus projetos", "Acompanhe o que cada projeto já tem e o que ainda precisa de revisão.");
        JSONArray projects;
        try { projects = new JSONArray(projectPrefs.getString("projects_json", "[]")); }
        catch (Exception e) { projects = new JSONArray(); }
        if (projects.length() == 0) {
            root.addView(text("Ainda não há projetos salvos. Vá à tela Produto e ligue as quatro IAs para criar o primeiro.", 13, muted, false));
            Button create = button("CRIAR MEU PRIMEIRO PROJETO");
            space(root, 12); root.addView(create, new LinearLayout.LayoutParams(-1, 54));
            create.setOnClickListener(v -> showPage("Produto"));
            return;
        }
        int completeCount = 0, reviewCount = 0;
        for (int i = 0; i < projects.length(); i++) {
            JSONObject p = projects.optJSONObject(i);
            if (p == null) continue;
            if ("Concluído".equals(p.optString("status", ""))) completeCount++;
            if (!p.optBoolean("reviewed", false)) reviewCount++;
        }
        LinearLayout overview = column(); overview.setPadding(13,12,13,12); overview.setBackground(shape(panel,14));
        overview.addView(text("RESUMO DA BIBLIOTECA",11,purple,true));
        overview.addView(text(projects.length() + " projetos salvos  •  " + completeCount + " concluídos  •  " + reviewCount + " aguardando revisão",12,white,true));
        root.addView(overview);
        space(root,12);
        for (int i = projects.length() - 1; i >= 0; i--) {
            JSONObject item = projects.optJSONObject(i);
            if (item == null) continue;
            final String projectId = item.optString("id", "");
            final String topic = item.optString("topic", "Projeto sem título");
            final String log = item.optString("log", "");
            final String productContent = item.optString("productContent", "");
            final String created = item.optString("created", "");
            final String projectStatus = item.optString("status", "Concluído");
            final boolean reviewed = item.optBoolean("reviewed", false);
            JSONObject results;
            try { results = new JSONObject(item.optString("agentResults", "{}")); }
            catch (Exception e) { results = new JSONObject(); }
            boolean hasProduct = !productContent.trim().isEmpty() || results.has("Criadora");
            boolean hasMarketing = !item.optString("marketingResult", "").trim().isEmpty() || results.has("Marketing");
            boolean hasSales = !item.optString("salesResult", "").trim().isEmpty() || results.has("Vendedora");
            String productLower = productContent.toLowerCase(java.util.Locale.ROOT);
            String[] expectedSections = {"sumário", "introdução", "capítulo", "checklist", "conclusão"};
            int detectedSections = 0;
            for (String expected : expectedSections) if (productLower.contains(expected)) detectedSections++;
            LinearLayout card = column(); card.setPadding(14, 12, 14, 12); card.setBackground(shape(panel, 14));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2); params.bottomMargin = 9; root.addView(card, params);
            card.addView(text(topic, 15, white, true));
            card.addView(text(created + "  •  " + projectStatus, 11, muted, false));
            String nextAgent = item.optString("nextAgent", "");
            if (!nextAgent.isEmpty()) card.addView(text("Próxima etapa para retomar: " + nextAgent, 11, Color.rgb(255, 190, 90), true));
            card.addView(text((hasProduct ? "✓ Produto" : "○ Produto pendente") + "     " + (hasMarketing ? "✓ Marketing" : "○ Marketing pendente"), 11, hasProduct && hasMarketing ? green : muted, true));
            card.addView(text((hasSales ? "✓ Vendas" : "○ Vendas pendente") + "     " + (reviewed ? "✓ Revisado" : "○ Revisão pendente"), 11, hasSales && reviewed ? green : muted, true));
            card.addView(text("Conteúdo: " + productContent.length() + " caracteres  •  Estrutura: " + detectedSections + "/5 seções identificadas", 10, muted, false));
            Button open = button("ABRIR PROJETO");
            card.addView(open, new LinearLayout.LayoutParams(-1, 46));
            open.setOnClickListener(v -> {
                if (workflowRunning || singleAgentRunning) {
                    Toast.makeText(this, "Aguarde a operação atual terminar antes de trocar de projeto.", Toast.LENGTH_SHORT).show();
                    return;
                }
                currentProjectId = projectId;
                projectPrefs.edit().putString("current_project_id", projectId).apply();
                savedTopic = topic; savedWorkflowLog = log; savedProductContent = productContent; lastAnswer = log;
                savedNextAgent = item.optString("nextAgent", "");
                productReviewed = item.optBoolean("reviewed", false);
                String agentResultsJson = item.optString("agentResults", "{}");
                String marketingSaved = item.optString("marketingResult", "");
                String salesSaved = item.optString("salesResult", "");
                try {
                    JSONObject agentResults = new JSONObject(agentResultsJson);
                    if (marketingSaved.isEmpty()) marketingSaved = agentResults.optString("Marketing", "");
                    if (salesSaved.isEmpty()) salesSaved = agentResults.optString("Vendedora", "");
                } catch (Exception ignored) { }
                projectPrefs.edit().putString("saved_topic", topic).putString("saved_workflow_log", log).putString("last_answer", log).putString("saved_product_content", productContent).putBoolean("product_reviewed", productReviewed).putString("saved_agent_results", agentResultsJson).putString("marketing_result", marketingSaved).putString("sales_result", salesSaved).putString("marketing_prompt", item.optString("marketingPrompt", "")).putString("sales_prompt", item.optString("salesPrompt", "")).putBoolean("workflow_in_progress", item.optBoolean("workflowInProgress", false)).putString("saved_next_agent", nextAgent).apply();
                showPage("Produto");
            });
            Button remove = button("EXCLUIR");
            remove.setTextSize(11); remove.setBackground(shape(Color.rgb(85, 38, 48), 12));
            card.addView(remove, new LinearLayout.LayoutParams(-1, 42));
            remove.setOnClickListener(v -> {
                if ((workflowRunning || singleAgentRunning) && projectId.equals(currentProjectId)) {
                    Toast.makeText(this, "Não é possível excluir o projeto enquanto as IAs estão trabalhando nele.", Toast.LENGTH_SHORT).show();
                    return;
                }
                deleteProject(projectId, topic, created);
            });
        }
    }
    private void deleteProject(String projectId, String topic, String created) {
        new AlertDialog.Builder(this)
            .setTitle("Excluir projeto?")
            .setMessage("O projeto \"" + topic + "\" será removido da biblioteca deste aparelho. Esta ação não pode ser desfeita.")
            .setNegativeButton("CANCELAR", (dialog, which) -> dialog.dismiss())
            .setPositiveButton("EXCLUIR", (dialog, which) -> {
                try {
                    JSONArray current = new JSONArray(projectPrefs.getString("projects_json", "[]"));
                    JSONArray updated = new JSONArray();
                    boolean removed = false;
                    for (int i = 0; i < current.length(); i++) {
                        JSONObject item = current.optJSONObject(i);
                        if (item == null) continue;
                        boolean sameProject = !projectId.isEmpty()
                            ? projectId.equals(item.optString("id"))
                            : topic.equals(item.optString("topic")) && created.equals(item.optString("created"));
                        if (!removed && sameProject) {
                            removed = true;
                            continue;
                        }
                        updated.put(item);
                    }
                    projectPrefs.edit().putString("projects_json", updated.toString()).apply();
                    if (removed && projectId.equals(currentProjectId)) {
                        currentProjectId = "";
                        projectPrefs.edit().remove("current_project_id").apply();
                    }
                    Toast.makeText(this, removed ? "Projeto excluído desta lista." : "Projeto não encontrado.", Toast.LENGTH_SHORT).show();
                    showPage("Projetos");
                } catch (Exception e) {
                    Toast.makeText(this, "Não foi possível excluir o projeto.", Toast.LENGTH_SHORT).show();
                }
            })
            .show();
    }

    private void updateLatestProjectReview() {
        try {
            JSONArray projects = new JSONArray(projectPrefs.getString("projects_json", "[]"));
            for (int i = projects.length() - 1; i >= 0; i--) {
                JSONObject item = projects.optJSONObject(i);
                if (item != null && ((!currentProjectId.isEmpty() && currentProjectId.equals(item.optString("id"))) || (currentProjectId.isEmpty() && savedTopic.equals(item.optString("topic"))))) {
                    item.put("reviewed", productReviewed);
                    projects.put(i, item);
                    projectPrefs.edit().putString("projects_json", projects.toString()).apply();
                    return;
                }
            }
        } catch (Exception ignored) { }
    }
    private void saveCompletedProject(String topic, String log) {
        try {
            JSONArray projects = new JSONArray(projectPrefs.getString("projects_json", "[]"));
            JSONObject item = null;
            int existingIndex = -1;
            if (!currentProjectId.isEmpty()) {
                for (int i = projects.length() - 1; i >= 0; i--) {
                    JSONObject candidate = projects.optJSONObject(i);
                    if (candidate != null && currentProjectId.equals(candidate.optString("id"))) {
                        item = candidate;
                        existingIndex = i;
                        break;
                    }
                }
            }
            if (item == null) {
                currentProjectId = String.valueOf(System.currentTimeMillis());
                projectPrefs.edit().putString("current_project_id", currentProjectId).apply();
                item = new JSONObject();
                item.put("id", currentProjectId);
                item.put("created", new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(new java.util.Date()));
            }
            item.put("topic", topic);
            item.put("log", log);
            item.put("productContent", savedProductContent == null ? "" : savedProductContent);
            JSONObject unifiedResults;
            try { unifiedResults = new JSONObject(projectPrefs.getString("saved_agent_results", "{}")); }
            catch (Exception ignored) { unifiedResults = new JSONObject(); }
            String marketingValue = projectPrefs.getString("marketing_result", "");
            String salesValue = projectPrefs.getString("sales_result", "");
            if (!marketingValue.trim().isEmpty()) unifiedResults.put("Marketing", marketingValue);
            if (!salesValue.trim().isEmpty()) unifiedResults.put("Vendedora", salesValue);
            item.put("agentResults", unifiedResults.toString());
            item.put("marketingResult", marketingValue);
            item.put("salesResult", salesValue);
            item.put("marketingPrompt", projectPrefs.getString("marketing_prompt", ""));
            item.put("salesPrompt", projectPrefs.getString("sales_prompt", ""));
            item.put("workflowInProgress", projectPrefs.getBoolean("workflow_in_progress", false));
            item.put("nextAgent", projectPrefs.getString("saved_next_agent", ""));
            item.put("status", (log.contains("Falha na etapa") || projectPrefs.getBoolean("workflow_in_progress", false)) ? "Parcial — revisar" : "Concluído");
            item.put("reviewed", productReviewed);
            if (existingIndex >= 0) projects.put(existingIndex, item);
            else projects.put(item);
            while (projects.length() > 30) projects.remove(0);
            projectPrefs.edit().putString("projects_json", projects.toString()).apply();
        } catch (Exception ignored) { }
    }
    private void buildLeads() {
        heading("Clientes e oportunidades","CRM local para organizar interessados e acompanhar cada conversa.");
        EditText leadName = edit("Nome do interessado (obrigatório)", 1);
        EditText leadEmail = edit("E-mail", 1);
        EditText leadPhone = edit("Telefone / WhatsApp", 1);
        EditText leadInterest = edit("Produto ou interesse", 2);
        root.addView(leadName, new LinearLayout.LayoutParams(-1, -2));
        space(root, 7); root.addView(leadEmail, new LinearLayout.LayoutParams(-1, -2));
        space(root, 7); root.addView(leadPhone, new LinearLayout.LayoutParams(-1, -2));
        space(root, 7); root.addView(leadInterest, new LinearLayout.LayoutParams(-1, -2));
        space(root, 9);
        Button add = button("＋  CADASTRAR INTERESSADO");
        root.addView(add, new LinearLayout.LayoutParams(-1, 50));
        add.setOnClickListener(v -> {
            String name = leadName.getText().toString().trim();
            String email = leadEmail.getText().toString().trim();
            String phone = leadPhone.getText().toString().trim();
            String interest = leadInterest.getText().toString().trim();
            if (name.isEmpty() || (email.isEmpty() && phone.isEmpty())) {
                Toast.makeText(this, "Informe o nome e pelo menos um contato (e-mail ou telefone).", Toast.LENGTH_LONG).show();
                return;
            }
            if (!email.isEmpty() && !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                Toast.makeText(this, "Confira o formato do e-mail.", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                JSONArray leads = new JSONArray(projectPrefs.getString("leads_json", "[]"));
                JSONObject lead = new JSONObject();
                lead.put("id", String.valueOf(System.currentTimeMillis()));
                lead.put("name", name); lead.put("email", email); lead.put("phone", phone);
                lead.put("interest", interest); lead.put("stage", "Novo");
                lead.put("created", new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(new java.util.Date()));
                leads.put(lead);
                projectPrefs.edit().putString("leads_json", leads.toString()).apply();
                Toast.makeText(this, "Interessado cadastrado neste aparelho.", Toast.LENGTH_SHORT).show();
                showPage("Clientes");
            } catch (Exception e) {
                Toast.makeText(this, "Não foi possível salvar o cadastro.", Toast.LENGTH_SHORT).show();
            }
        });

        space(root, 12);
        Button exportLeads = button("⇩  EXPORTAR CLIENTES (CSV)");
        exportLeads.setTextSize(12);
        root.addView(exportLeads, new LinearLayout.LayoutParams(-1, 46));
        exportLeads.setOnClickListener(v -> exportLeadsCsv());
        space(root, 18);
        JSONArray leads;
        try { leads = new JSONArray(projectPrefs.getString("leads_json", "[]")); }
        catch (Exception e) { leads = new JSONArray(); }
        int active = 0, customers = 0;
        for (int i = 0; i < leads.length(); i++) {
            JSONObject lead = leads.optJSONObject(i);
            if (lead == null) continue;
            String stage = lead.optString("stage", "Novo");
            if (!"Cliente".equals(stage) && !"Perdido".equals(stage)) active++;
            if ("Cliente".equals(stage)) customers++;
        }
        root.addView(text("ACOMPANHAMENTO", 13, purple, true));
        root.addView(text(leads.length() + " cadastrados  •  " + active + " em andamento  •  " + customers + " clientes", 12, muted, false));
        space(root, 10);
        EditText leadSearch = edit("Buscar por nome, e-mail, telefone ou interesse", 1);
        leadSearch.setText(projectPrefs.getString("leads_filter_query", ""));
        root.addView(leadSearch, new LinearLayout.LayoutParams(-1, -2));
        String[] stageOptions = {"Todos", "Novo", "Contato iniciado", "Interessado", "Cliente", "Perdido"};
        String selectedStage = projectPrefs.getString("leads_filter_stage", "Todos");
        Button stageFilter = button("ETAPA: " + selectedStage.toUpperCase(java.util.Locale.ROOT));
        root.addView(stageFilter, new LinearLayout.LayoutParams(-1, 42));
        stageFilter.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Filtrar por etapa")
            .setItems(stageOptions, (dialog, which) -> {
                projectPrefs.edit().putString("leads_filter_stage", stageOptions[which]).apply();
                showPage("Clientes");
            }).show());
        Button applyFilter = button("APLICAR BUSCA");
        root.addView(applyFilter, new LinearLayout.LayoutParams(-1, 42));
        applyFilter.setOnClickListener(v -> {
            projectPrefs.edit().putString("leads_filter_query", leadSearch.getText().toString().trim()).apply();
            showPage("Clientes");
        });
        Button clearFilter = button("LIMPAR FILTROS");
        root.addView(clearFilter, new LinearLayout.LayoutParams(-1, 38));
        clearFilter.setOnClickListener(v -> {
            projectPrefs.edit().putString("leads_filter_query", "").putString("leads_filter_stage", "Todos").apply();
            showPage("Clientes");
        });
        space(root, 8);
        if (leads.length() == 0) {
            root.addView(text("Ainda não há interessados cadastrados. Adicione um contato recebido por seus canais de divulgação.", 12, muted, false));
            return;
        }
        String filterQuery = projectPrefs.getString("leads_filter_query", "").trim().toLowerCase(java.util.Locale.ROOT);
        String filterStage = projectPrefs.getString("leads_filter_stage", "Todos");
        int visibleLeads = 0;
        for (int i = leads.length() - 1; i >= 0; i--) {
            JSONObject lead = leads.optJSONObject(i);
            if (lead == null) continue;
            final String id = lead.optString("id");
            final String name = lead.optString("name");
            final String email = lead.optString("email");
            final String phone = lead.optString("phone");
            final String interest = lead.optString("interest");
            final String created = lead.optString("created");
            final String stage = lead.optString("stage", "Novo");
            String searchable = (name + " " + email + " " + phone + " " + interest).toLowerCase(java.util.Locale.ROOT);
            if (!filterQuery.isEmpty() && !searchable.contains(filterQuery)) continue;
            if (!"Todos".equals(filterStage) && !filterStage.equals(stage)) continue;
            visibleLeads++;
            LinearLayout card = column(); card.setPadding(13, 11, 13, 11); card.setBackground(shape(panel, 14));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2); cp.bottomMargin = 8; root.addView(card, cp);
            card.addView(text(name, 15, white, true));
            if (!email.isEmpty()) card.addView(text("E-mail: " + email, 11, muted, false));
            if (!phone.isEmpty()) card.addView(text("Telefone: " + phone, 11, muted, false));
            if (!interest.isEmpty()) card.addView(text("Interesse: " + interest, 11, muted, false));
            card.addView(text("Cadastro: " + created, 10, muted, false));
            Button stageButton = button("ETAPA: " + stage.toUpperCase() + "  •  ALTERAR");
            stageButton.setTextSize(11); card.addView(stageButton, new LinearLayout.LayoutParams(-1, 43));
            stageButton.setOnClickListener(v -> {
                String[] stages = {"Novo", "Contato iniciado", "Interessado", "Cliente", "Perdido"};
                new AlertDialog.Builder(this).setTitle("Atualizar etapa").setItems(stages, (dialog, which) -> updateLeadStage(id, stages[which])).show();
            });
            Button prepareSales = button("🤖  PREPARAR ABORDAGEM COM A VENDEDORA");
            prepareSales.setTextSize(10); card.addView(prepareSales, new LinearLayout.LayoutParams(-1, 42));
            prepareSales.setOnClickListener(v -> prepareLeadSalesPrompt(name, interest, stage));
            Button contact = button("COMPARTILHAR DADOS PARA CONTATO");
            contact.setTextSize(10); card.addView(contact, new LinearLayout.LayoutParams(-1, 42));
            contact.setOnClickListener(v -> {
                String details = "Contato: " + name + (email.isEmpty() ? "" : "\\nE-mail: " + email) +
                    (phone.isEmpty() ? "" : "\\nTelefone: " + phone) +
                    (interest.isEmpty() ? "" : "\\nInteresse: " + interest);
                Intent share = new Intent(Intent.ACTION_SEND); share.setType("text/plain");
                share.putExtra(Intent.EXTRA_TEXT, details);
                startActivity(Intent.createChooser(share, "Compartilhar contato"));
            });
            Button remove = button("EXCLUIR CADASTRO");
            remove.setTextSize(10); remove.setBackground(shape(Color.rgb(85, 38, 48), 12));
            card.addView(remove, new LinearLayout.LayoutParams(-1, 40));
            remove.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Excluir interessado?").setMessage("O cadastro será removido deste aparelho.")
                .setNegativeButton("CANCELAR", (d, w) -> d.dismiss())
                .setPositiveButton("EXCLUIR", (d, w) -> deleteLead(id)).show());
        }
        if (visibleLeads == 0) {
            root.addView(text("Nenhum cadastro corresponde aos filtros selecionados.", 12, muted, false));
        } else {
            root.addView(text(visibleLeads + " contato(s) exibido(s).", 11, muted, false));
        }
    }

    private void prepareLeadSalesPrompt(String name, String interest, String stage) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("Prepare uma abordagem comercial personalizada para este interessado, usando somente os dados abaixo. ");
        prompt.append("Entregue uma primeira mensagem curta, uma alternativa mais consultiva e uma pergunta aberta para entender a necessidade. ");
        prompt.append("Não envie a mensagem, não presuma consentimento, não invente histórico, urgência, descontos ou características do produto. ");
        prompt.append("Respeite a etapa atual do funil e deixe claro o que precisa ser confirmado por mim.\n\n");
        prompt.append("Nome: ").append(name).append("\n");
        prompt.append("Interesse informado: ").append(interest.isEmpty() ? "Não informado" : interest).append("\n");
        prompt.append("Etapa atual: ").append(stage).append("\n");
        prompt.append("Produto/serviço e condições: ainda precisam ser confirmados, se não estiverem descritos.");
        projectPrefs.edit().putString("sales_prompt", prompt.toString()).apply();
        showPage("Vendas");
        Toast.makeText(this, "Abordagem preparada. Revise os dados e gere a mensagem.", Toast.LENGTH_LONG).show();
    }

    private String csvCell(String value) {
        String safe = value == null ? "" : value.replace("\r", " ").replace("\n", " ");
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private void exportLeadsCsv() {
        try {
            JSONArray leads = new JSONArray(projectPrefs.getString("leads_json", "[]"));
            if (leads.length() == 0) {
                Toast.makeText(this, "Cadastre pelo menos um interessado antes de exportar.", Toast.LENGTH_SHORT).show();
                return;
            }
            StringBuilder csv = new StringBuilder("\uFEFFNome;E-mail;Telefone;Interesse;Etapa;Data de cadastro\n");
            for (int i = 0; i < leads.length(); i++) {
                JSONObject lead = leads.optJSONObject(i);
                if (lead == null) continue;
                csv.append(csvCell(lead.optString("name"))).append(';')
                    .append(csvCell(lead.optString("email"))).append(';')
                    .append(csvCell(lead.optString("phone"))).append(';')
                    .append(csvCell(lead.optString("interest"))).append(';')
                    .append(csvCell(lead.optString("stage", "Novo"))).append(';')
                    .append(csvCell(lead.optString("created"))).append('\n');
            }
            createTextExport(csv.toString(), "clientes_robo_4_em_1.csv");
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível preparar a exportação.", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateLeadStage(String id, String stage) {
        try {
            JSONArray leads = new JSONArray(projectPrefs.getString("leads_json", "[]"));
            for (int i = 0; i < leads.length(); i++) {
                JSONObject lead = leads.optJSONObject(i);
                if (lead != null && id.equals(lead.optString("id"))) { lead.put("stage", stage); break; }
            }
            projectPrefs.edit().putString("leads_json", leads.toString()).apply();
            showPage("Clientes");
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível atualizar a etapa.", Toast.LENGTH_SHORT).show();
        }
    }

    private void deleteLead(String id) {
        try {
            JSONArray leads = new JSONArray(projectPrefs.getString("leads_json", "[]"));
            JSONArray updated = new JSONArray();
            for (int i = 0; i < leads.length(); i++) {
                JSONObject lead = leads.optJSONObject(i);
                if (lead != null && !id.equals(lead.optString("id"))) updated.put(lead);
            }
            projectPrefs.edit().putString("leads_json", updated.toString()).apply();
            showPage("Clientes");
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível excluir o cadastro.", Toast.LENGTH_SHORT).show();
        }
    }

    private void buildTeam() {
        heading("Equipe de IAs","Cada agente tem uma responsabilidade dentro da operação.");
        addAgentCard("🎨 Criadora","Desenvolve conceito, público, estrutura e conteúdo inicial.");
        addAgentCard("💰 Vendedora","Prepara oferta, argumentos, atendimento e chamadas para ação.");
        addAgentCard("📣 Marketing","Produz roteiros, títulos, legendas e plano de divulgação.");
        addAgentCard("🧠 Cérebro","Coordena a sequência, identifica pendências e recomenda prioridades.");
        space(root,14);
        root.addView(text("Acompanhamento",14,purple,true));
        root.addView(text("Na tela Produto, o registro de cada etapa aparece enquanto a operação é executada.",12,muted,false));
        space(root,12);
        Button startTeam = button("▶  LIGAR AS QUATRO IAs");
        root.addView(startTeam,new LinearLayout.LayoutParams(-1,54));
        startTeam.setOnClickListener(v -> showPage("Produto"));
    }
    private void addAgentCard(String name,String desc) {
        LinearLayout c=column(); c.setPadding(14,12,14,12); c.setBackground(shape(panel,14));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.topMargin=7; root.addView(c,p);
        c.addView(text(name,15,white,true)); c.addView(text(desc,12,muted,false));
    }
    private void copyText(String value, String message) {
        if (value == null || value.trim().isEmpty() || value.equals("O resultado aparecerá aqui.") || value.equals("A oferta aparecerá aqui.")) {
            Toast.makeText(this, "Ainda não há conteúdo para copiar.", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("ROBÔ 4 EM 1", value));
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }
    private void runSingle(String agent, String prompt, Button run, TextView output) {
        if (workflowRunning || singleAgentRunning) { Toast.makeText(this, "Aguarde a operação atual terminar antes de iniciar outra IA.", Toast.LENGTH_SHORT).show(); return; }
        if (prompt.trim().isEmpty()) { Toast.makeText(this,"Descreva o que precisa primeiro.",Toast.LENGTH_SHORT).show(); return; }
        if (agent.equals("Marketing")) projectPrefs.edit().putString("marketing_prompt", prompt).apply();
        else if (agent.equals("Vendedora")) projectPrefs.edit().putString("sales_prompt", prompt).apply();
        singleAgentRunning = true;
        run.setEnabled(false); run.setText("TRABALHANDO...");
        network.execute(() -> {
            String answer = "";
            String failure = null;
            try { answer = requestAgent(agentKeyFor(agent),prompt); }
            catch(Exception e) { failure = "Falha ao chamar a IA: " + (e.getMessage()==null ? "erro desconhecido" : e.getMessage()) + ". Verifique a internet e tente novamente."; }
            final String value=answer;
            final String error=failure;
            runOnUiThread(() -> {
                if (error != null) {
                    // Mantém o texto anterior visível; a falha é comunicada sem apagar o resultado salvo.
                    Toast.makeText(this, error + " O resultado anterior foi mantido.", Toast.LENGTH_LONG).show();
                } else {
                    output.setText(value);
                    lastAnswer=value;
                    SharedPreferences.Editor editor = projectPrefs.edit().putString("last_answer",value);
                    if (agent.equals("Marketing")) editor.putString("marketing_result", value);
                    else if (agent.equals("Vendedora")) editor.putString("sales_result", value);
                    editor.apply();
                    updateCurrentProjectAgentResult(agent, prompt, value);
                }
                singleAgentRunning = false;
                run.setEnabled(true);
                run.setText(agent.equals("Marketing")?"GERAR PLANO DE MARKETING":"PREPARAR OFERTA DE VENDA");
            });
        });
    }
    private void updateCurrentProjectAgentResult(String agent, String prompt, String value) {
        if (currentProjectId == null || currentProjectId.isEmpty()) return;
        try {
            JSONArray projects = new JSONArray(projectPrefs.getString("projects_json", "[]"));
            for (int i = projects.length() - 1; i >= 0; i--) {
                JSONObject item = projects.optJSONObject(i);
                if (item == null || !currentProjectId.equals(item.optString("id"))) continue;
                if (agent.equals("Marketing")) {
                    item.put("marketingResult", value);
                    item.put("marketingPrompt", prompt);
                } else if (agent.equals("Vendedora")) {
                    item.put("salesResult", value);
                    item.put("salesPrompt", prompt);
                }
                JSONObject agentResults;
                try { agentResults = new JSONObject(item.optString("agentResults", "{}")); }
                catch (Exception ignored) { agentResults = new JSONObject(); }
                agentResults.put(agent, value);
                item.put("agentResults", agentResults.toString());
                projectPrefs.edit()
                    .putString("saved_agent_results", agentResults.toString())
                    .putString("projects_json", projects.toString())
                    .apply();
                return;
            }
        } catch (Exception ignored) { }
    }

    private void startWorkflow(Button launch, boolean resume) {
        if (workflowRunning || singleAgentRunning) { Toast.makeText(this, "Aguarde a IA atual terminar antes de iniciar a operação completa.", Toast.LENGTH_SHORT).show(); return; }
        String topic = productInput.getText().toString().trim();
        if (topic.isEmpty()) { Toast.makeText(this,"Informe o produto que deseja criar.",Toast.LENGTH_SHORT).show(); return; }
        if (resume && (!topic.equals(savedTopic) || !(savedWorkflowLog.contains("Falha na etapa") || projectPrefs.getBoolean("workflow_in_progress", false)))) {
            Toast.makeText(this,"Abra um projeto interrompido para continuar.",Toast.LENGTH_SHORT).show();
            return;
        }
        workflowRunning=true; savedTopic=topic;
        projectPrefs.edit().putBoolean("workflow_in_progress", true).apply();
        if (!resume) {
            currentProjectId = "";
            projectPrefs.edit().remove("current_project_id").apply();
            savedWorkflowLog="Solicitação: "+topic+"\n\nPreparando a sequência de trabalho...";
            savedProductContent="";
            productReviewed=false;
            savedNextAgent = "Criadora";
            projectPrefs.edit().putString("saved_next_agent", savedNextAgent).remove("saved_product_content").putBoolean("product_reviewed", false).putString("saved_agent_results","{}").putString("marketing_result","").putString("sales_result","").putString("marketing_prompt","").putString("sales_prompt","").apply();
        }
        projectPrefs.edit().putString("saved_topic",savedTopic).putString("saved_workflow_log",savedWorkflowLog).apply();
        launch.setEnabled(false); launch.setText("OPERAÇÃO EM ANDAMENTO...");
        workflowStatus.setText("Iniciando equipe...");
        workflowLog.setText("Solicitação: "+topic+"\n\nPreparando a sequência de trabalho...");
        network.execute(() -> {
            JSONObject completedResults;
            try { completedResults = new JSONObject(resume ? projectPrefs.getString("saved_agent_results", "{}") : "{}"); }
            catch (Exception ignored) { completedResults = new JSONObject(); }
            StringBuilder log=new StringBuilder("PROJETO: "+topic+"\n\n");
            String context=topic;
            String[] agentNames = {"Criadora","Vendedora","Marketing","Cérebro"};
            for (String prior : agentNames) {
                if (completedResults.has(prior)) {
                    String priorAnswer=completedResults.optString(prior,"");
                    context += "\n\nRESULTADO "+prior+":\n"+priorAnswer;
                    log.append("━━━━━━━━━━━━━━━━━━━━\n").append(prior.toUpperCase()).append("\n").append(priorAnswer).append("\n\n");
                }
            }
            if (resume && completedResults.has("Criadora")) savedProductContent=completedResults.optString("Criadora","");
            String[][] steps = {
                {"Criadora","CRIE O PRODUTO DIGITAL, não apenas uma ideia. Tema: "+topic+". Entregue título, subtítulo, público-alvo, problema resolvido, promessa realista, formato e sumário. Depois escreva uma primeira edição útil e bem organizada: introdução; 4 capítulos numerados, cada um com explicação desenvolvida, passos práticos, exemplo concreto e exercício; checklist de aplicação; conclusão; glossário se necessário; e descrição comercial curta. Use títulos Markdown (#, ## e ###) para estruturar o PDF e o sumário. Não repita ideias para aumentar volume. Se o tema exigir mais conteúdo do que cabe em uma resposta, priorize uma edição inicial coerente e informe objetivamente o que ainda precisa ser ampliado. Preço somente como hipótese. Não invente pesquisas, fontes, estatísticas ou resultados."},
                {"Vendedora","Com base no contexto acumulado abaixo, prepare uma oferta honesta. Inclua descrição, benefícios verificáveis, o que está incluído, objeções e chamada para ação. Não invente depoimentos, clientes, pagamentos ou vendas."},
                {"Marketing","Com base no contexto acumulado abaixo, crie um roteiro de vídeo de 30 segundos, título, legenda, hashtags e calendário inicial de 3 publicações. Não afirme que criou um arquivo de vídeo."},
                {"Cérebro","Coordene e revise o pacote descrito no contexto acumulado abaixo. Faça uma revisão crítica, liste lacunas, próximos passos em ordem e o que precisa de aprovação humana. Não afirme publicação ou venda concluída."}
            };
            boolean ok=true;
            String pendingNextAgent = "";
            for (String[] step:steps) {
                final String name=step[0];
                if (completedResults.has(name)) continue;
                pendingNextAgent = name;
                savedNextAgent = name;
                projectPrefs.edit().putString("saved_next_agent", name).apply();
                saveCompletedProject(topic, log.toString());
                final String progressLog=log.toString()+"\n⏳ "+name+" está trabalhando...";
                savedWorkflowLog=progressLog;
                projectPrefs.edit().putString("saved_workflow_log",progressLog).apply();
                saveCompletedProject(topic, progressLog);
                runOnUiThread(() -> { workflowStatus.setText("IA trabalhando: "+name); workflowLog.setText(progressLog); });
                try {
                    String prompt = step[1] + "\n\nCONTEXTO ACUMULADO DA OPERAÇÃO:\n";
                    // Mantém a requisição abaixo do limite de 8.000 caracteres da API.
                    int available = Math.max(0, 7000 - prompt.length());
                    String safeContext = context.length() > available
                        ? "[Parte anterior resumida para caber no limite. Contexto mais recente:]\n" + context.substring(Math.max(0, context.length() - Math.max(0, available - 90)))
                        : context;
                    String answer=requestAgent(agentKeyFor(name),prompt+safeContext);
                    // Não marca uma etapa como concluída se o provedor avisou que cortou a resposta.
                    // Assim, o botão de retomada poderá refazer somente essa etapa.
                    if (answer.contains("[AVISO: a resposta atingiu o limite de tamanho e pode estar incompleta.]")) {
                        if ("Criadora".equals(name)) {
                            savedProductContent = answer;
                            projectPrefs.edit().putString("saved_product_content", answer).apply();
                        }
                        log.append(answer).append("\n\n");
                        throw new Exception("A resposta de " + name + " ficou incompleta por limite de tamanho. A etapa poderá ser refeita ao continuar o projeto.");
                    }
                    if ("Criadora".equals(name)) {
                        savedProductContent = answer;
                        projectPrefs.edit().putString("saved_product_content", answer).apply();
                    }
                    log.append("━━━━━━━━━━━━━━━━━━━━\n").append(name.toUpperCase()).append("\n").append(answer).append("\n\n");
                    completedResults.put(name, answer);
                    projectPrefs.edit().putString("saved_agent_results",completedResults.toString()).apply();
                    pendingNextAgent = "";
                    for (String[] candidate : steps) {
                        if (!completedResults.has(candidate[0])) { pendingNextAgent = candidate[0]; break; }
                    }
                    savedNextAgent = pendingNextAgent;
                    projectPrefs.edit().putString("saved_next_agent", pendingNextAgent).apply();
                    context += "\n\nRESULTADO "+name+":\n"+answer;
                    final String snapshot=log.toString();
                    savedWorkflowLog=snapshot;
                    projectPrefs.edit().putString("saved_workflow_log",snapshot).apply();
                    saveCompletedProject(topic, snapshot);
                    runOnUiThread(() -> workflowLog.setText(snapshot));
                } catch(Exception e) {
                    ok=false; log.append("\nFalha na etapa ").append(name).append(": ").append(e.getMessage());
                    break;
                }
            }
            final String finalLog=log.toString(); final boolean completed=ok;
            if (completed) pendingNextAgent = "";
            savedNextAgent = pendingNextAgent;
            projectPrefs.edit().putString("saved_topic",topic).putString("saved_workflow_log",finalLog).putString("last_answer",finalLog).putString("saved_next_agent", pendingNextAgent).putBoolean("workflow_in_progress", false).apply();
            saveCompletedProject(topic, finalLog);
            runOnUiThread(() -> {
                workflowLog.setText(finalLog);
                workflowStatus.setText(completed?"Operação concluída. Revise o material antes de publicar.":"Operação interrompida. Confira a mensagem e tente novamente.");
                workflowStatus.setTextColor(completed?green:Color.rgb(255,150,130));
                workflowRunning=false; launch.setEnabled(true); launch.setText("▶  LIGAR AS IAs E CRIAR PRODUTO");
                lastAnswer=finalLog; savedWorkflowLog=finalLog;
                if (exportPdfButton != null) exportPdfButton.setEnabled(true);
            });
        });
    }
    private String agentKeyFor(String agent) {
        if(agent.equals("Criadora")) return "criadora";
        if(agent.equals("Vendedora")) return "vendedora";
        if(agent.equals("Marketing")) return "marketing";
        return "cerebro";
    }
    private String requestAgent(String agent, String message) throws Exception {
        HttpURLConnection c=null;
        try {
            c=(HttpURLConnection)new URL(BACKEND_URL).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(90000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json; charset=utf-8");
            c.setRequestProperty("Accept","application/json");
            JSONObject payload=new JSONObject();
            payload.put("agent",agent);
            payload.put("message",message);
            try(OutputStream out=c.getOutputStream()){
                out.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status=c.getResponseCode();
            InputStream stream=(status>=200&&status<300)?c.getInputStream():c.getErrorStream();
            if(stream==null) throw new Exception("Servidor respondeu sem conteúdo (HTTP "+status+").");
            StringBuilder raw=new StringBuilder();
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))){
                String line;
                while((line=reader.readLine())!=null) raw.append(line);
            }
            if(raw.length()==0) throw new Exception("Resposta vazia do servidor (HTTP "+status+").");
            JSONObject data;
            try { data=new JSONObject(raw.toString()); }
            catch(Exception parseError) { throw new Exception("Resposta inválida do servidor (HTTP "+status+")."); }
            if(status<200||status>=300||!data.optBoolean("ok")) {
                String detail=data.optString("error","Falha na IA");
                throw new Exception(detail+" (HTTP "+status+")");
            }
            String answer=data.optString("answer","").trim();
            if(answer.isEmpty()) throw new Exception("A IA retornou uma resposta vazia. Tente novamente.");
            return answer;
        } finally {
            if(c!=null)c.disconnect();
        }
    }
    @Override protected void onDestroy(){network.shutdownNow();super.onDestroy();}
}
