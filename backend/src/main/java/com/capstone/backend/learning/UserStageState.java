package com.capstone.backend.learning;

import com.capstone.backend.user.User;
import jakarta.persistence.*;

@Entity
@Table(name="user_stage_states", uniqueConstraints=@UniqueConstraint(columnNames={"user_id","stage_order"}))
public class UserStageState {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(optional=false) @JoinColumn(name="user_id") private User user;
    @Column(name="stage_order", nullable=false) private int stageOrder;
    @Column(nullable=false) private double observedPosterior;
    @Column(nullable=false) private double nextQuestionPrior;
    @Column(nullable=false) private long changeCount;
    @Column(nullable=false) private long answerCount;
    @Column(nullable=false) private String parameterVersion;
    protected UserStageState() {}
    public UserStageState(User user,int stage,double observed,double nextPrior,String version) {
        this.user=user; this.stageOrder=stage; this.observedPosterior=observed;
        this.nextQuestionPrior=nextPrior; this.parameterVersion=version;
    }
    public void record(double current,double nextPrior,String version,boolean changed) {
        observedPosterior=current; nextQuestionPrior=nextPrior;
        parameterVersion=version; answerCount++;
        if(changed) changeCount++;
    }
    public User getUser(){return user;}
    public int getStageOrder(){return stageOrder;}
    public double getObservedPosterior(){return observedPosterior;}
    public double getNextQuestionPrior(){return nextQuestionPrior;}
    public long getChangeCount(){return changeCount;}
    public long getAnswerCount(){return answerCount;}
    public String getParameterVersion(){return parameterVersion;}
}
