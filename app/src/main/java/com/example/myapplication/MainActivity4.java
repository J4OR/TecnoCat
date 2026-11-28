package com.example.myapplication;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity4 extends AppCompatActivity {

    private static final long BANNER_INTERVAL_MS = 8_000L;
    private static final long BANNER_TRANSITION_MS = 350L;
    private final Handler bannerHandler = new Handler(Looper.getMainLooper());
    private final int[] bannerImages = {
            R.drawable.banner_technocat,
            R.drawable.banner_promo_mes,
            R.drawable.banner_celulares,
            R.drawable.banner_gaming,
            R.drawable.banner_alto_rendimiento
    };
    private ImageView bannerImageView;
    private LinearLayout bannerDots;
    private LinearLayout featuredContainer;
    private final Set<String> favoriteIds = new HashSet<>();
    private DatabaseReference favoritesRef;
    private ValueEventListener favoritesListener;
    private int currentBannerIndex;
    private final Runnable bannerSlideTask = new Runnable() {
        @Override
        public void run() {
            if (bannerImageView == null || bannerImages.length < 2) return;

            int nextIndex = (currentBannerIndex + 1) % bannerImages.length;
            float slideDistance = Math.max(1f, bannerImageView.getWidth() * 0.12f);
            bannerImageView.animate().cancel();
            bannerImageView.animate()
                    .alpha(0f)
                    .translationX(-slideDistance)
                    .setDuration(BANNER_TRANSITION_MS)
                    .withEndAction(() -> {
                        if (bannerImageView == null) return;
                        currentBannerIndex = nextIndex;
                        bannerImageView.setImageResource(bannerImages[currentBannerIndex]);
                        updateBannerDots();
                        bannerImageView.setTranslationX(slideDistance);
                        bannerImageView.animate()
                                .alpha(1f)
                                .translationX(0f)
                                .setDuration(BANNER_TRANSITION_MS)
                                .start();
                    })
                    .start();
            bannerHandler.postDelayed(this, BANNER_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeUtils.applySavedTheme(this);

        EdgeToEdge.enable(this);
        setContentView(R.layout.menu);
        bannerImageView = findViewById(R.id.iv_banner_img);
        bannerDots = findViewById(R.id.home_banner_dots);
        featuredContainer = findViewById(R.id.ll_featured_products);
        HorizontalScrollView featuredScroll = findViewById(R.id.hs_featured_products);
        featuredScroll.addOnLayoutChangeListener((view, left, top, right, bottom,
                                                  oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) sizeFeaturedCards();
        });
        updateBannerDots();
        findViewById(R.id.btn_home_search).setOnClickListener(v -> openCatalog(true));
        findViewById(R.id.tv_home_all_categories).setOnClickListener(v -> openCatalog(false));
        findViewById(R.id.tv_home_all_featured).setOnClickListener(v -> openCatalog(false));

        // Clic en categoría Celulares
        View clCatCelulares = findViewById(R.id.cl_cat_celulares);
        if (clCatCelulares != null) {
            clCatCelulares.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity4.this, MainActivity5.class);
                intent.putExtra("FILTER_CATEGORY", "Celulares");
                startActivity(intent);
            });
        }

        // Clic en categoría Computadoras
        View clCatComputadoras = findViewById(R.id.cl_cat_computadoras);
        if (clCatComputadoras != null) {
            clCatComputadoras.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity4.this, MainActivity5.class);
                intent.putExtra("FILTER_CATEGORY", "Computadores");
                startActivity(intent);
            });
        }

        cargarProductosDestacados();

        // Configurar barra de navegación inferior
        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.HOME);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }

    private void cargarProductosDestacados() {
        TextView featuredState = findViewById(R.id.tv_featured_state);
        HorizontalScrollView featuredScroll = findViewById(R.id.hs_featured_products);
        if (featuredState == null || featuredScroll == null || featuredContainer == null) return;

        FirebaseDatabase.getInstance().getReference("productos")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        List<DataSnapshot> activeProducts = new ArrayList<>();
                        for (DataSnapshot product : snapshot.getChildren()) {
                            if (!Boolean.FALSE.equals(product.child("activo").getValue(Boolean.class))) {
                                activeProducts.add(product);
                            }
                        }

                        if (activeProducts.isEmpty()) {
                            featuredScroll.setVisibility(View.GONE);
                            featuredState.setVisibility(View.VISIBLE);
                            featuredState.setText(R.string.featured_products_empty);
                            return;
                        }

                        Collections.shuffle(activeProducts);
                        int productCount = Math.min(5, activeProducts.size());
                        featuredContainer.removeAllViews();
                        for (int index = 0; index < productCount; index++) {
                            agregarProductoDestacado(activeProducts.get(index), featuredContainer);
                        }

                        featuredState.setVisibility(View.GONE);
                        featuredScroll.setVisibility(View.VISIBLE);
                        featuredScroll.post(MainActivity4.this::sizeFeaturedCards);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        featuredScroll.setVisibility(View.GONE);
                        featuredState.setVisibility(View.VISIBLE);
                        featuredState.setText(R.string.error_loading_products);
                    }
                });
    }

    private void agregarProductoDestacado(DataSnapshot product, LinearLayout container) {
        if (ProductShowcaseCard.id(product) == null) return;
        View card = getLayoutInflater().inflate(R.layout.item_catalog_product, container, false);
        ProductShowcaseCard.bind(this, card, product, favoriteIds);
        View image = card.findViewById(R.id.cv_img);
        image.getLayoutParams().height = dp(143);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(155), -2);
        if (container.getChildCount() > 0) params.setMarginStart(dp(8));
        container.addView(card, params);
    }

    private void openCatalog(boolean search) {
        Intent intent = new Intent(this, MainActivity5.class);
        intent.putExtra("FOCUS_CATALOG_SEARCH", search);
        startActivity(intent);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void sizeFeaturedCards() {
        int width = findViewById(R.id.hs_featured_products).getWidth();
        if (width <= dp(8)) return;
        int cardWidth = (width - dp(8)) / 2;
        for (int i = 0; i < featuredContainer.getChildCount(); i++) {
            View card = featuredContainer.getChildAt(i);
            if (card.getLayoutParams().width != cardWidth) {
                card.getLayoutParams().width = cardWidth;
                card.requestLayout();
            }
        }
    }

    private void updateBannerDots() {
        bannerDots.removeAllViews();
        for (int index = 0; index < bannerImages.length; index++) {
            boolean current = index == currentBannerIndex;
            View dot = new View(this);
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(8));
            background.setColor(ContextCompat.getColor(this, current
                    ? R.color.product_detail_accent : R.color.product_detail_border));
            dot.setBackground(background);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(current ? 11 : 5), dp(5));
            params.setMargins(dp(2), 0, dp(2), 0);
            bannerDots.addView(dot, params);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        favoriteIds.clear();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        favoritesRef = FirebaseDatabase.getInstance().getReference("favoritos").child(user.getUid());
        favoritesListener = favoritesRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                favoriteIds.clear();
                for (DataSnapshot favorite : snapshot.getChildren()) {
                    if (Boolean.TRUE.equals(favorite.getValue(Boolean.class))) favoriteIds.add(favorite.getKey());
                }
                for (int i = 0; i < featuredContainer.getChildCount(); i++) {
                    View card = featuredContainer.getChildAt(i);
                    ProductShowcaseCard.showFavorite(card, favoriteIds.contains(card.getTag()));
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) { }
        });
    }

    @Override
    protected void onStop() {
        if (favoritesRef != null && favoritesListener != null) {
            favoritesRef.removeEventListener(favoritesListener);
            favoritesRef = null;
            favoritesListener = null;
        }
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.HOME);
        bannerHandler.removeCallbacks(bannerSlideTask);
        bannerHandler.postDelayed(bannerSlideTask, BANNER_INTERVAL_MS);
    }

    @Override
    protected void onPause() {
        bannerHandler.removeCallbacks(bannerSlideTask);
        if (bannerImageView != null) bannerImageView.animate().cancel();
        super.onPause();
    }

}
