package com.amstudio.upmart;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.amstudio.upmart.models.SubCategoryModel;
import com.amstudio.upmart.utils.CategoryIconHelper;
import java.util.List;

public class CategoryAdapter extends RecyclerView.Adapter<CategoryAdapter.ViewHolder> {

    private List<SubCategoryModel> subCategories;

    public CategoryAdapter(List<SubCategoryModel> subCategories) {
        this.subCategories = subCategories;
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        public final ImageView image;
        public final TextView name;

        public ViewHolder(View view) {
            super(view);
            image = view.findViewById(R.id.subcategory_image);
            name = view.findViewById(R.id.subcategory_name);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_subcategory_grid, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        SubCategoryModel subCategory = subCategories.get(position);
        holder.name.setText(subCategory.getSubCategoryName());

        CategoryIconHelper.loadCategoryIcon(
                holder.image,
                subCategory.getSubCategoryImage(),
                subCategory.getSubCategoryName()
        );

        holder.itemView.setOnClickListener(v -> {
            android.content.Intent intent = new android.content.Intent(v.getContext(), ProductListActivity.class);
            intent.putExtra("subcategory", subCategory.getSubCategoryName());
            intent.putExtra("title", subCategory.getSubCategoryName());
            v.getContext().startActivity(intent);
        });
    }

    @Override
    public int getItemCount() {
        return subCategories != null ? subCategories.size() : 0;
    }

    public void updateData(List<SubCategoryModel> newSubCategories) {
        this.subCategories = newSubCategories;
        notifyDataSetChanged();
    }
}

