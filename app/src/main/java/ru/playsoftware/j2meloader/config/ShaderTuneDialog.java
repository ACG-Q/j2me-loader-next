/*
 *  Copyright 2020 Yury Kharchenko
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package ru.playsoftware.j2meloader.config;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.widget.Toast;

import java.text.DecimalFormat;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.slider.Slider;
import ru.playsoftware.j2meloader.R;
import ru.playsoftware.j2meloader.config.ShaderInfo.Setting;
import ru.playsoftware.j2meloader.databinding.DialogShaderTuneBinding;
import ru.playsoftware.j2meloader.databinding.DialogShaderTuneItemBinding;

public class ShaderTuneDialog extends DialogFragment {

	private static final String SHADER_KEY = "shader";
	private ShaderInfo shader;
	private final Slider[] seekBars = new Slider[4];
	private Callback callback;
	private float[] values;

	DialogShaderTuneBinding parentBinding;

	static ShaderTuneDialog newInstance(ShaderInfo shader) {
		ShaderTuneDialog fragment = new ShaderTuneDialog();
		Bundle args = new Bundle();
		args.putParcelable(SHADER_KEY, shader);
		fragment.setArguments(args);
		fragment.setCancelable(false);
		return fragment;
	}

	@Override
	public void onAttach(@NonNull Context context) {
		super.onAttach(context);
		if (context instanceof Callback) {
			callback = ((Callback) context);
		}
		Bundle bundle = requireArguments();
		shader = bundle.getParcelable(SHADER_KEY);
		if (shader == null) {
			Toast.makeText(context, R.string.error, Toast.LENGTH_SHORT).show();
			dismiss();
			return;
		}
		values = shader.values;
	}

	@NonNull
	@Override
	public Dialog onCreateDialog(Bundle savedInstanceState) {
		LayoutInflater inflater = LayoutInflater.from(getContext());
		parentBinding = DialogShaderTuneBinding.inflate(inflater);

		Setting[] settings = shader.settings;
		DecimalFormat format = new DecimalFormat("#.######");
		for (int i = 0; i < 4; i++) {
			Setting setting = settings[i];
			if (setting == null) continue;

			DialogShaderTuneItemBinding childBinding = DialogShaderTuneItemBinding.inflate(
				inflater, parentBinding.container, false);

			seekBars[i] = childBinding.shaderSettingValue;
			float value = values != null ? values[i] : setting.def;
			childBinding.shaderSettingName.setText(getString(R.string.shader_setting, setting.name, format.format(value)));
			if (setting.step <= 0.0f) {
				setting.step = (setting.max - setting.min) / 100.0f;
			}
			int max = Math.max(1, (int) ((setting.max - setting.min) / setting.step));
			childBinding.shaderSettingValue.setValueTo(max);
			int progress = Math.max(0, Math.min(max, (int) ((value - setting.min) / setting.step)));
			childBinding.shaderSettingValue.setValue(progress);
			childBinding.shaderSettingValue.addOnChangeListener((slider, newValue, fromUser) -> {
				String text = format.format(setting.min + (newValue * setting.step));
				childBinding.shaderSettingName.setText(getString(R.string.shader_setting, setting.name, text));
			});
			parentBinding.container.addView(
				childBinding.getRoot()
			);
		}

		parentBinding.negativeButton.setOnClickListener(v1 -> dismiss());
		parentBinding.positiveButton.setOnClickListener(v1 -> onClickOk());
		parentBinding.neutralButton.setOnClickListener(v1 -> onClickReset());
		return new MaterialAlertDialogBuilder(requireActivity())
			.setTitle(R.string.shader_tuning)
			.setView(parentBinding.getRoot())
			.create();
	}

	private void onClickReset() {
		for (int i = 0; i < 4; i++) {
			Slider slider = seekBars[i];
			if (slider == null) continue;
			Setting s = shader.settings[i];
			float progress = (s.def - s.min) / s.step;
			slider.setValue(Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), progress)));
		}
	}

	private void onClickOk() {
		float[] values = new float[4];
		for (int i = 0, sbValuesLength = seekBars.length; i < sbValuesLength; i++) {
			Slider bar = seekBars[i];
			if (bar == null) continue;
			Setting setting = shader.settings[i];
			values[i] = bar.getValue() * setting.step + setting.min;
		}
		callback.onTuneComplete(values);
		dismiss();
	}

	interface Callback {
		void onTuneComplete(float[] values);
	}

	@Override
	public void onDestroyView() {
		super.onDestroyView();
		parentBinding = null;
	}
}
