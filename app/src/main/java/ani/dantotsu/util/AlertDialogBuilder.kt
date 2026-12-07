package ani.dantotsu.util

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import ani.dantotsu.R
import ani.dantotsu.px
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AlertDialogBuilder(private val context: Context) {
    private var title: String? = null
    private var message: String? = null
    private var posButtonTitle: String? = null
    private var negButtonTitle: String? = null
    private var neutralButtonTitle: String? = null
    private var onPositiveButtonClick: (() -> Unit)? = null
    private var onNegativeButtonClick: (() -> Unit)? = null
    private var onNeutralButtonClick: (() -> Unit)? = null
    private var items: Array<String>? = null
    private var checkedItems: BooleanArray? = null
    private var onItemsSelected: ((BooleanArray) -> Unit)? = null
    private var selectedItemIndex: Int = -1
    private var onItemSelected: ((Int) -> Unit)? = null
    private var customView: View? = null
    private var onShow: (() -> Unit)? = null
    private var attach: ((dialog: AlertDialog) -> Unit)? = null
    private var onDismiss: (() -> Unit)? = null
    private var onCancel: (() -> Unit)? = null
    private var cancelable: Boolean = true
    private var dismissOnSelect: Boolean = true
    fun setCancelable(cancelable: Boolean): AlertDialogBuilder {
        this.cancelable = cancelable
        return this
    }

    fun setOnShowListener(onShow: () -> Unit): AlertDialogBuilder {
        this.onShow = onShow
        return this
    }

    fun setOnCancelListener(onCancel: () -> Unit): AlertDialogBuilder {
        this.onCancel = onCancel
        return this
    }

    fun setTitle(title: String?): AlertDialogBuilder {
        this.title = title
        return this
    }

    fun setTitle(int: Int, formatArgs: Int? = null): AlertDialogBuilder {
        this.title = context.getString(int, formatArgs)
        return this
    }

    fun setMessage(message: String?): AlertDialogBuilder {
        this.message = message
        return this
    }

    fun setMessage(stringInt: Int, vararg formatArgs: Any): AlertDialogBuilder {
        this.message = context.getString(stringInt, *formatArgs)
        return this
    }

    fun setCustomView(view: View): AlertDialogBuilder {
        this.customView = view
        return this
    }

    fun setCustomView(layoutResId: Int): AlertDialogBuilder {
        this.customView = View.inflate(context, layoutResId, null)
        return this
    }

    fun setPosButton(title: String?, onClick: (() -> Unit)? = null): AlertDialogBuilder {
        this.posButtonTitle = title
        this.onPositiveButtonClick = onClick
        return this
    }

    fun setPosButton(
        int: Int,
        formatArgs: Int? = null,
        onClick: (() -> Unit)? = null
    ): AlertDialogBuilder {
        this.posButtonTitle = context.getString(int, formatArgs)
        this.onPositiveButtonClick = onClick
        return this
    }

    fun setNegButton(title: String?, onClick: (() -> Unit)? = null): AlertDialogBuilder {
        this.negButtonTitle = title
        this.onNegativeButtonClick = onClick
        return this
    }

    fun setNegButton(
        int: Int,
        formatArgs: Int? = null,
        onClick: (() -> Unit)? = null
    ): AlertDialogBuilder {
        this.negButtonTitle = context.getString(int, formatArgs)
        this.onNegativeButtonClick = onClick
        return this
    }

    fun setNeutralButton(title: String?, onClick: (() -> Unit)? = null): AlertDialogBuilder {
        this.neutralButtonTitle = title
        this.onNeutralButtonClick = onClick
        return this
    }

    fun setNeutralButton(
        int: Int,
        formatArgs: Int? = null,
        onClick: (() -> Unit)? = null
    ): AlertDialogBuilder {
        this.neutralButtonTitle = context.getString(int, formatArgs)
        this.onNeutralButtonClick = onClick
        return this
    }

    fun attach(attach: ((dialog: AlertDialog) -> Unit)?): AlertDialogBuilder {
        this.attach = attach
        return this
    }

    fun onDismiss(onDismiss: (() -> Unit)? = null): AlertDialogBuilder {
        this.onDismiss = onDismiss
        return this
    }

    fun singleChoiceItems(
        items: Array<String>,
        selectedItemIndex: Int = -1,
        dismissOnSelect: Boolean = true,
        onItemSelected: (Int) -> Unit,

    ): AlertDialogBuilder {
        this.items = items
        this.selectedItemIndex = selectedItemIndex
        this.onItemSelected = onItemSelected
        this.dismissOnSelect = dismissOnSelect
        return this
    }

    fun multiChoiceItems(
        items: Array<String>,
        checkedItems: BooleanArray? = null,
        onItemsSelected: (BooleanArray) -> Unit
    ): AlertDialogBuilder {
        this.items = items
        this.checkedItems = checkedItems ?: BooleanArray(items.size) { false }
        this.onItemsSelected = onItemsSelected
        return this
    }

    fun show() {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return // Ensure context is valid

        val builder = MaterialAlertDialogBuilder(context)
        if (title != null) builder.setTitle(title)
        if (message != null) builder.setMessage(message)
        if (customView != null) builder.setView(customView)
        if (items != null) {
            if (onItemSelected != null) {
                builder.setSingleChoiceItems(items, selectedItemIndex) { dialog, which ->
                    selectedItemIndex = which
                    onItemSelected?.invoke(which)
                    if (dismissOnSelect) {
                        dialog.dismiss()
                    }
                }
            } else if (checkedItems != null && onItemsSelected != null) {
                builder.setMultiChoiceItems(items, checkedItems) { _, which, isChecked ->
                    val current = checkedItems ?: return@setMultiChoiceItems
                    current[which] = isChecked
                    onItemsSelected?.invoke(current)
                }
            }
        }
        if (posButtonTitle != null) {
            builder.setPositiveButton(posButtonTitle) { dialog, _ ->
                onPositiveButtonClick?.invoke()
                dialog.dismiss()
            }
        }
        if (negButtonTitle != null) {
            builder.setNegativeButton(negButtonTitle) { dialog, _ ->
                onNegativeButtonClick?.invoke()
                dialog.dismiss()
            }
        }
        if (neutralButtonTitle != null) {
            builder.setNeutralButton(neutralButtonTitle) { dialog, _ ->
                onNeutralButtonClick?.invoke()
                dialog.dismiss()
            }
        }
        if (onCancel != null) {
            builder.setOnCancelListener {
                onCancel?.invoke()
            }
        }
        builder.setCancelable(cancelable)
        val dialog = builder.create()
        attach?.invoke(dialog)
        dialog.setOnDismissListener {
            onDismiss?.invoke()
        }
        val hasCustom = customView != null
        dialog.setOnShowListener {
            styleExpressiveDialog(context, dialog, hasCustomView = hasCustom)
            onShow?.invoke()
        }
        val hostActivity = context as? android.app.Activity
        if (hostActivity != null && (hostActivity.isFinishing || hostActivity.isDestroyed)) return
        prepareExpressiveWindow(context, dialog, hasCustomView = hasCustom)
        dialog.show()
    }

    companion object {
        fun prepareExpressiveWindow(
            context: Context,
            dialog: AlertDialog,
            hasCustomView: Boolean = false,
        ) {
            dialog.window?.apply {
                val screenWidth = context.resources.displayMetrics.widthPixels
                val maxCardDp = if (hasCustomView) 520f else 400f
                val maxWindowWidth = maxCardDp.px + 32f.px
                if (hasCustomView || screenWidth > maxWindowWidth) {
                    val targetWidth = minOf(screenWidth, maxWindowWidth)
                    setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
                }
                val surfaceHigh = MaterialColors.getColor(
                    context,
                    com.google.android.material.R.attr.colorSurfaceContainerHigh,
                    0,
                )
                val outline = MaterialColors.getColor(
                    context,
                    com.google.android.material.R.attr.colorOutlineVariant,
                    0,
                )
                if (surfaceHigh != 0) {
                    val bg = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 28f.px.toFloat()
                        setColor(surfaceHigh)
                        if (outline != 0) setStroke(1f.px.coerceAtLeast(1), outline)
                    }
                    setBackgroundDrawable(InsetDrawable(bg, 16f.px))
                }
                setDimAmount(0.5f)
                attributes.windowAnimations = android.R.style.Animation_Dialog
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val params = attributes
                    params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    params.setBlurBehindRadius(20)
                    attributes = params
                }
            }
        }

        fun styleExpressiveDialog(
            context: Context,
            dialog: AlertDialog,
            hasCustomView: Boolean = false,
        ) {
            val screenWidth = context.resources.displayMetrics.widthPixels
            val maxCardDp = if (hasCustomView) 520f else 400f
            val maxWindowWidth = maxCardDp.px + 32f.px
            if (hasCustomView || screenWidth > maxWindowWidth) {
                val targetWidth = minOf(screenWidth, maxWindowWidth)
                if (dialog.window?.attributes?.width != targetWidth) {
                    dialog.window?.setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
                }
            }

            val poppinsBold = ResourcesCompat.getFont(context, R.font.poppins_bold)
            val poppinsSemi = ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
            val poppinsReg = ResourcesCompat.getFont(context, R.font.poppins_family)

            val onSurface = MaterialColors.getColor(
                context, com.google.android.material.R.attr.colorOnSurface, 0
            )
            val onSurfaceVar = MaterialColors.getColor(
                context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0
            )
            val primary = MaterialColors.getColor(
                context, androidx.appcompat.R.attr.colorPrimary, 0
            )
            val onPrimary = MaterialColors.getColor(
                context, com.google.android.material.R.attr.colorOnPrimary, 0
            )

            val titleView = dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)
                ?: context.resources.getIdentifier("alertTitle", "id", "android")
                    .takeIf { it != 0 }
                    ?.let { dialog.findViewById<TextView>(it) }
            titleView?.apply {
                typeface = poppinsBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                if (onSurface != 0) setTextColor(onSurface)
            }

            dialog.findViewById<TextView>(android.R.id.message)?.apply {
                typeface = poppinsReg
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setLineSpacing(0f, 1.25f)
                if (onSurfaceVar != 0) setTextColor(onSurfaceVar)
            }

            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.apply {
                isAllCaps = false
                typeface = poppinsBold
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                if (primary != 0 && onPrimary != 0) {
                    if (this is MaterialButton) {
                        backgroundTintList = ColorStateList.valueOf(primary)
                        cornerRadius = 20f.px
                        insetTop = 0
                        insetBottom = 0
                        rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(onPrimary, 40))
                    } else {
                        backgroundTintList = null
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 20f.px.toFloat()
                            setColor(primary)
                        }
                    }
                    setTextColor(onPrimary)
                    minHeight = 40f.px
                    minimumHeight = 40f.px
                    setPadding(20f.px, 8f.px, 20f.px, 8f.px)
                }
            }
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.apply {
                isAllCaps = false
                typeface = poppinsSemi
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                if (primary != 0) setTextColor(primary)
                setPadding(14f.px, 8f.px, 14f.px, 8f.px)
                (layoutParams as? ViewGroup.MarginLayoutParams)?.marginEnd = 8f.px
            }
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL)?.apply {
                isAllCaps = false
                typeface = poppinsSemi
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                if (onSurfaceVar != 0) setTextColor(onSurfaceVar)
                setPadding(12f.px, 8f.px, 12f.px, 8f.px)
            }
        }
    }
}

fun Context.customAlertDialog(): AlertDialogBuilder {
    return AlertDialogBuilder(this)
}
