package com.example.myapplication;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.text.NumberFormat;
import java.util.Locale;

public class MainActivity10 extends AppCompatActivity {
    private DatabaseReference productosRef;
    private TextView status;
    private final ValueEventListener productosListener = new ValueEventListener() {
        @Override
        public void onDataChange(@NonNull DataSnapshot snapshot) {
            long celulares = 0;
            long computadoras = 0;
            for (DataSnapshot producto : snapshot.getChildren()) {
                Object categoria = producto.child("categoria").getValue();
                if (categoria instanceof String) {
                    String nombre = CatalogFilters.normalize((String) categoria);
                    if (nombre.contains("cel")) {
                        celulares++;
                    } else if (nombre.contains("comp")) {
                        computadoras++;
                    }
                }
            }
            actualizarResumen(snapshot.getChildrenCount(), celulares, computadoras);
            status.setVisibility(View.GONE);
        }

        @Override
        public void onCancelled(@NonNull DatabaseError error) {
            status.setText(R.string.dashboard_load_error);
            status.setVisibility(View.VISIBLE);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.admin_panel);

        status = findViewById(R.id.tv_dashboard_status);
        productosRef = FirebaseDatabase.getInstance().getReference("productos");
        findViewById(R.id.cl_manage_products).setOnClickListener(v ->
                startActivity(new Intent(this, MainActivity11.class)));
        findViewById(R.id.cl_manage_users).setOnClickListener(v ->
                startActivity(new Intent(this, ManageUsersActivity.class)));
        findViewById(R.id.btn_dashboard_add_product).setOnClickListener(v ->
                startActivity(new Intent(this, MainActivity12.class)));

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        productosRef.addValueEventListener(productosListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.NONE);
    }

    @Override
    protected void onStop() {
        productosRef.removeEventListener(productosListener);
        super.onStop();
    }

    private void actualizarResumen(long total, long celulares, long computadoras) {
        Locale locale = getResources().getConfiguration().getLocales().get(0);
        NumberFormat numeros = NumberFormat.getIntegerInstance(locale);
        NumberFormat porcentajes = NumberFormat.getPercentInstance(locale);
        String totalTexto = numeros.format(total);
        String celularesTexto = numeros.format(celulares);
        String computadorasTexto = numeros.format(computadoras);
        long otros = total - celulares - computadoras;

        texto(R.id.tv_total_count).setText(totalTexto);
        texto(R.id.tv_cel_count).setText(celularesTexto);
        texto(R.id.tv_comp_count).setText(computadorasTexto);
        texto(R.id.tv_cel_percent).setText(porcentajes.format(total == 0 ? 0 : (double) celulares / total));
        texto(R.id.tv_comp_percent).setText(porcentajes.format(total == 0 ? 0 : (double) computadoras / total));

        texto(R.id.tv_dashboard_phones_legend).setText(getString(
                R.string.dashboard_category_count, getString(R.string.cat_celulares), celularesTexto));
        texto(R.id.tv_dashboard_computers_legend).setText(getString(
                R.string.dashboard_category_count, getString(R.string.cat_computadoras), computadorasTexto));
        TextView otrasCategorias = texto(R.id.tv_dashboard_other_legend);
        otrasCategorias.setText(getString(
                R.string.dashboard_category_count, getString(R.string.dashboard_other_category), numeros.format(otros)));
        otrasCategorias.setVisibility(otros > 0 ? View.VISIBLE : View.GONE);

        actualizarSegmento(R.id.v_dashboard_phones_segment, celulares);
        actualizarSegmento(R.id.v_dashboard_computers_segment, computadoras);
        actualizarSegmento(R.id.v_dashboard_other_segment, otros);
    }

    private TextView texto(int id) {
        return findViewById(id);
    }

    private void actualizarSegmento(int id, long cantidad) {
        View segmento = findViewById(id);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) segmento.getLayoutParams();
        params.weight = cantidad;
        segmento.setLayoutParams(params);
        segmento.setVisibility(cantidad > 0 ? View.VISIBLE : View.GONE);
    }
}
