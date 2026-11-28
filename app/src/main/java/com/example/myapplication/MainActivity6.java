package com.example.myapplication;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class MainActivity6 extends AppCompatActivity {

    private ImageView ivProduct;
    private TextView tvName, tvPrice;
    private String productId;
    private String photoUri, photoBase64;
    private View whatsapp;
    private DatabaseReference productRef;
    private ValueEventListener productListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.detail_phone);

        ivProduct = findViewById(R.id.iv_product);
        tvName = findViewById(R.id.tv_detail_name);
        tvPrice = findViewById(R.id.tv_detail_price);
        showPrice(null);
        renderAvailability(null, R.string.catalog_stock_unknown);
        ivProduct.setOnClickListener(v -> showProductPhoto());
        ivProduct.setEnabled(false);
        findViewById(R.id.btn_store_directions).setOnClickListener(v -> {
            Intent intent = new Intent(this, StoreMapActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(intent);
        });

        ImageView ivFavorite = findViewById(R.id.iv_fav);
        if (ivFavorite != null) {
            ivFavorite.setOnClickListener(v -> confirmarAgregarFavorito());
        }

        ImageView ivBack = findViewById(R.id.iv_back);
        if (ivBack != null) {
            ivBack.setOnClickListener(v -> finish());
        }

        whatsapp = findViewById(R.id.btn_whatsapp);
        whatsapp.setOnClickListener(v -> openWhatsApp());
        setWhatsappEnabled(false);

        // Obtener datos pasados por Intent
        if (getIntent() != null) {
            productId = getIntent().getStringExtra("PRODUCT_ID");
            String nombre = getIntent().getStringExtra("PRODUCT_NAME");
            String precio = getIntent().getStringExtra("PRODUCT_PRICE");

            if (nombre != null && tvName != null) tvName.setText(nombre);
            if (precio != null) showPrice(precio);
        }

        if (productId != null && !productId.isEmpty()) {
            if (ivFavorite != null) actualizarEstadoFavorito(ivFavorite);
            cargarDetallesDesdeFirebase(productId);
        }

        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.CATALOG);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.CATALOG);
    }

    private void cargarDetallesDesdeFirebase(String id) {
        productRef = FirebaseDatabase.getInstance().getReference("productos").child(id);
        productListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!snapshot.exists()) {
                    tvName.setText(R.string.catalog_product_removed);
                    showPrice(null);
                    renderAvailability(snapshot, R.string.catalog_product_removed);
                    findViewById(R.id.detail_specifications_section).setVisibility(View.GONE);
                    findViewById(R.id.tv_detail_metadata).setVisibility(View.GONE);
                    setWhatsappEnabled(false);
                    cargarImagen(null, null);
                    return;
                }

                boolean hasSpecs = ProductSpecifications.showDetails(findViewById(R.id.ll_specifications), snapshot);
                findViewById(R.id.detail_specifications_section).setVisibility(hasSpecs ? View.VISIBLE : View.GONE);
                renderMetadata(snapshot);
                String nombre = snapshot.child("nombre").getValue(String.class);
                Object precioObj = snapshot.child("precio").getValue();
                String imgUri = snapshot.child("imagenUri").getValue(String.class);
                String imgBase64 = snapshot.child("imagenBase64").getValue(String.class);

                if (tvName != null && nombre != null) tvName.setText(nombre);
                showPrice(precioObj == null ? null : getString(R.string.price_amount_format, PriceUtils.format(precioObj)));
                boolean published = !Boolean.FALSE.equals(snapshot.child("activo").getValue(Boolean.class));
                renderAvailability(snapshot, published ? 0 : R.string.catalog_product_removed);
                setWhatsappEnabled(published);

                cargarImagen(imgUri, imgBase64);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                setWhatsappEnabled(false);
                renderAvailability(null, R.string.catalog_product_load_error);
            }
        };
        productRef.addValueEventListener(productListener);
    }

    private void cargarImagen(String imgUri, String imgBase64) {
        photoUri = imgUri;
        photoBase64 = imgBase64;
        ivProduct.setEnabled((imgUri != null && !imgUri.isEmpty()) || (imgBase64 != null && !imgBase64.isEmpty()));
        ImageUtils.cargarImagen(this, ivProduct, imgUri, imgBase64);
    }

    private void setWhatsappEnabled(boolean enabled) {
        whatsapp.setEnabled(enabled);
        whatsapp.setAlpha(enabled ? 1f : .45f);
    }

    private void openWhatsApp() {
        String product = tvName.getText().toString();
        String price = tvPrice.getText().toString();
        if (!price.isEmpty()) product += " (" + price + ")";
        String message = getString(R.string.catalog_whatsapp_message, product);
        StoreContact.openWhatsApp(this, message);
    }

    private void renderAvailability(DataSnapshot product, int message) {
        TextView badge = findViewById(R.id.tv_product_availability);
        if (message == 0) {
            Object stock = product.child("stock").getValue();
            java.math.BigDecimal quantity = CatalogFilters.price(stock);
            message = quantity == null || quantity.signum() < 0 ? R.string.catalog_stock_unknown
                    : quantity.signum() == 0 ? R.string.catalog_stock_unavailable : R.string.catalog_stock_available;
        }
        int background;
        int foreground;
        if (message == R.string.catalog_stock_available) {
            background = 0xff10362e;
            foreground = 0xff58e2aa;
        } else if (message == R.string.catalog_stock_unavailable || message == R.string.catalog_product_removed) {
            background = 0xff48252d;
            foreground = 0xffffb5be;
        } else {
            background = 0xff263446;
            foreground = 0xfff3f7ff;
        }
        badge.setText(getString(R.string.product_detail_availability, getString(message)));
        badge.setContentDescription(getString(message));
        badge.setTextColor(foreground);
        badge.setBackgroundTintList(ColorStateList.valueOf(background));
    }

    private void showPrice(String price) {
        tvPrice.setText(price);
        findViewById(R.id.detail_price_group).setVisibility(price == null || price.trim().isEmpty()
                ? View.GONE : View.VISIBLE);
    }

    private void renderMetadata(DataSnapshot product) {
        TextView metadata = findViewById(R.id.tv_detail_metadata);
        String category = product.child("categoria").getValue(String.class);
        Object brandValue = product.child("marca").getValue();
        String brand = brandValue instanceof String ? ((String) brandValue).trim() : "";
        String categoryText = category == null ? "" : category.trim();
        String text = categoryText.isEmpty() ? brand : brand.isEmpty() ? categoryText
                : getString(R.string.product_detail_metadata, categoryText, brand);
        metadata.setText(text);
        metadata.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showProductPhoto() {
        android.widget.FrameLayout viewport = new android.widget.FrameLayout(this);
        viewport.setBackgroundColor(android.graphics.Color.BLACK);
        ProductPhotoView photo = new ProductPhotoView(this);
        photo.setContentDescription(tvName.getText());
        int height = (int) (getResources().getDisplayMetrics().heightPixels * .65f);
        viewport.addView(photo, new android.widget.FrameLayout.LayoutParams(-1, height));
        ImageUtils.cargarImagen(this, photo, photoUri, photoBase64);
        new AlertDialog.Builder(this)
                .setView(viewport)
                .setPositiveButton(R.string.catalog_photo_close, null)
                .show();
    }

    @Override
    protected void onDestroy() {
        if (productRef != null && productListener != null) productRef.removeEventListener(productListener);
        super.onDestroy();
    }

    private void actualizarEstadoFavorito(ImageView icono) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || productId == null || productId.isEmpty()) return;
        FirebaseDatabase.getInstance().getReference("favoritos").child(user.getUid()).child(productId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!isFinishing()) {
                            mostrarIconoFavorito(icono, snapshot.exists(), snapshot.exists());
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) { }
                });
    }

    private void confirmarAgregarFavorito() {
        new AlertDialog.Builder(this)
                .setMessage(R.string.favorite_confirm_add)
                .setPositiveButton(R.string.btn_yes, (dialog, which) -> guardarFavorito())
                .setNegativeButton(R.string.btn_no, null)
                .show();
    }

    private void guardarFavorito() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(this, R.string.favorite_login_required, Toast.LENGTH_SHORT).show();
            return;
        }
        if (productId == null || productId.trim().isEmpty()) {
            Toast.makeText(this, R.string.favorite_product_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        FirebaseDatabase.getInstance().getReference("favoritos").child(user.getUid()).child(productId)
                .setValue(true)
                .addOnSuccessListener(unused -> {
                    ImageView icon = findViewById(R.id.iv_fav);
                    if (icon != null) mostrarIconoFavorito(icon, true, true);
                    Toast.makeText(this, R.string.favorite_added, Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(error -> Toast.makeText(this, R.string.favorite_save_error, Toast.LENGTH_SHORT).show());
    }

    private void mostrarIconoFavorito(ImageView icon, boolean favorito, boolean animar) {
        icon.setImageResource(favorito ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
        icon.setContentDescription(getString(favorito
                ? R.string.favorite_accessibility_saved
                : R.string.favorite_accessibility_add));
        if (!animar) return;
        icon.animate().cancel();
        icon.setScaleX(0.78f);
        icon.setScaleY(0.78f);
        icon.animate()
                .scaleX(1.18f)
                .scaleY(1.18f)
                .setDuration(110)
                .withEndAction(() -> icon.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(100)
                        .start())
                .start();
    }
}
