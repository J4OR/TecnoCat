package com.example.myapplication;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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

public class MainActivity11 extends AppCompatActivity {

    private LinearLayout llProductsContainer;
    private TextView listStatus;
    private DatabaseReference productosRef;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.admin_product);

        llProductsContainer = findViewById(R.id.ll_products_container);
        listStatus = findViewById(R.id.tv_admin_list_status);
        productosRef = FirebaseDatabase.getInstance().getReference("productos");
        findViewById(R.id.iv_back).setOnClickListener(v -> finish());

        TextView btnAddProduct = findViewById(R.id.btn_add_product);
        if (btnAddProduct != null) {
            btnAddProduct.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity11.this, MainActivity12.class);
                startActivity(intent);
            });
        }

        cargarProductos();

        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.NONE);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.NONE);
    }

    private void cargarProductos() {
        productosRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (llProductsContainer == null) return;
                llProductsContainer.removeAllViews();

                if (!snapshot.exists() || !snapshot.hasChildren()) {
                    listStatus.setText(R.string.empty_products_admin);
                    return;
                }
                for (DataSnapshot productSnapshot : snapshot.getChildren()) {
                    String id = productSnapshot.getKey();
                    String nombre = productSnapshot.child("nombre").getValue(String.class);
                    String categoria = productSnapshot.child("categoria").getValue(String.class);
                    Object precioObj = productSnapshot.child("precio").getValue();
                    String imagenUri = productSnapshot.child("imagenUri").getValue(String.class);
                    String imagenBase64 = productSnapshot.child("imagenBase64").getValue(String.class);
                    Boolean activo = productSnapshot.child("activo").getValue(Boolean.class);
                    boolean productoActivo = activo == null || activo;

                    View itemView = getLayoutInflater().inflate(R.layout.item_product, llProductsContainer, false);

                    TextView tvName = itemView.findViewById(R.id.tv_product_name);
                    TextView tvPrice = itemView.findViewById(R.id.tv_product_price);
                    TextView tvStatus = itemView.findViewById(R.id.tv_product_status);
                    TextView tvCategory = itemView.findViewById(R.id.tv_product_category);
                    ImageView ivImage = itemView.findViewById(R.id.iv_product_image);
                    ImageView ivDelete = itemView.findViewById(R.id.iv_delete);

                    if (tvName != null) {
                        tvName.setText(nombre != null && !nombre.trim().isEmpty()
                                ? nombre : getString(R.string.admin_product_fallback));
                    }
                    tvCategory.setText(categoria != null && !categoria.trim().isEmpty()
                            ? categoria : getString(R.string.admin_product_other_category));

                    if (tvPrice != null) {
                        if (precioObj != null) {
                            tvPrice.setText(getString(R.string.price_amount_format, PriceUtils.format(precioObj)));
                        } else {
                            tvPrice.setText(R.string.price_zero);
                        }
                    }

                    if (tvStatus != null) {
                        tvStatus.setText(productoActivo ? R.string.status_active : R.string.status_inactive);
                        tvStatus.setBackgroundResource(productoActivo
                                ? R.drawable.bg_showcase_help : R.drawable.bg_admin_delete);
                        tvStatus.setTextColor(androidx.core.content.ContextCompat.getColor(
                                MainActivity11.this,
                                productoActivo ? R.color.register_valid : R.color.profile_logout_text));
                    }

                    if (ivImage != null) {
                        ImageUtils.cargarImagen(MainActivity11.this, ivImage, imagenUri, imagenBase64);
                    }

                    ImageView ivEdit = itemView.findViewById(R.id.iv_edit);

                    if (ivDelete != null && id != null) {
                        ivDelete.setOnClickListener(v -> {
                            Intent intent = new Intent(MainActivity11.this, MainActivity14.class);
                            intent.putExtra("PRODUCT_ID", id);
                            startActivity(intent);
                        });
                    }

                    if (ivEdit != null && id != null) {
                        ivEdit.setOnClickListener(v -> {
                            Intent intent = new Intent(MainActivity11.this, MainActivity13.class);
                            intent.putExtra("PRODUCT_ID", id);
                            startActivity(intent);
                        });
                    }

                    llProductsContainer.addView(itemView);
                }
                int count = llProductsContainer.getChildCount();
                listStatus.setText(getResources().getQuantityString(R.plurals.showcase_product_count, count, count));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                listStatus.setText(R.string.error_loading_products);
                Toast.makeText(MainActivity11.this, "Error al cargar productos: " + error.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

}
