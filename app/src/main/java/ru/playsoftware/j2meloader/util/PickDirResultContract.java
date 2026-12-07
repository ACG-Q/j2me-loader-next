/*
 *  Copyright 2021 Yury Kharchenko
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

package ru.playsoftware.j2meloader.util;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.activity.result.contract.ActivityResultContract;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;

import ru.playsoftware.j2meloader.config.Config;
import ru.playsoftware.j2meloader.filepicker.FilePickerActivity;

public class PickDirResultContract extends ActivityResultContract<String, Uri> {
	@NonNull
	@Override
	public Intent createIntent(@NonNull Context context, String input) {
		Intent i = new Intent(context, FilePickerActivity.class);
		i.putExtra(FilePickerActivity.EXTRA_MODE, FilePickerActivity.MODE_DIR);
		i.putExtra(FilePickerActivity.EXTRA_MULTI, false);
		i.putExtra(FilePickerActivity.EXTRA_START_PATH,
				input == null ? Config.getEmulatorDir() : input);
		return i;
	}

	@Override
	public Uri parseResult(int resultCode, @Nullable Intent intent) {
		if (resultCode != Activity.RESULT_OK || intent == null) {
			return null;
		}
		ArrayList<String> paths = intent.getStringArrayListExtra(FilePickerActivity.EXTRA_PATHS);
		if (paths == null || paths.isEmpty()) {
			return null;
		}
		return Uri.fromFile(new File(paths.get(0)));
	}
}
