package com.ymid.wakeonlan.quickaccess;

import android.os.Build;
import android.service.controls.Control;
import android.service.controls.ControlsProviderService;
import android.service.controls.actions.ControlAction;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import org.reactivestreams.FlowAdapters;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Flow;
import java.util.function.Consumer;

import com.ymid.wakeonlan.persistence.repository.DeviceRepository;
import com.ymid.wakeonlan.security.AuthenticatedDeviceActionActivity;
import io.reactivex.Flowable;
import io.reactivex.processors.ReplayProcessor;
import io.reactivex.schedulers.Schedulers;

@RequiresApi(api = Build.VERSION_CODES.R)
public class QuickAccessProviderService extends ControlsProviderService {

    private final Map<String, ReplayProcessor<Control>> processorMap = new HashMap<>();

    @NonNull
    @Override
    public Flow.Publisher<Control> createPublisherForAllAvailable() {
        return FlowAdapters.toFlowPublisher(
                Flowable.defer(() -> Flowable.fromIterable(StatelessControlService.createStatelessControls(this)))
                        .subscribeOn(Schedulers.io()));
    }

    @NonNull
    @Override
    public Flow.Publisher<Control> createPublisherFor(@NonNull List<String> controlIds) {
        ReplayProcessor<Control> processor = ReplayProcessor.create();
        controlIds.forEach(id -> processorMap.put(id, processor));

        Schedulers.io().scheduleDirect(() ->
                StatefulControlService.createAndUpdateStatefulControls(controlIds, processor, this));

        return FlowAdapters.toFlowPublisher(processor);
    }

    @Override
    public void onDestroy() {
        StatefulControlService.stopAllStatusTesters();
        super.onDestroy();
    }

    @Override
    public void performControlAction(@NonNull String controlId, @NonNull ControlAction action, @NonNull Consumer<Integer> consumer) {
        ReplayProcessor<Control> processor = processorMap.get(controlId);
        if (processor == null) {
            consumer.accept(ControlAction.RESPONSE_FAIL);
            return;
        }

        consumer.accept(ControlAction.RESPONSE_OK);

        DeviceRepository.getInstance(this).getByIdAsync(Integer.parseInt(controlId), device -> {
            if (device != null) {
                // A service cannot open the prompt over Device Controls, so it asks through a notification
                AuthenticatedDeviceActionActivity.requestFromBackground(this, device, AuthenticatedDeviceActionActivity.ACTION_WAKE);
                Schedulers.io().scheduleDirect(() ->
                        StatefulControlService.createAndUpdateStatefulControl(controlId, processor, this));
            }
        });
    }
}
